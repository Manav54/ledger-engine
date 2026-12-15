package com.manav.ledger.service;

import com.manav.ledger.dto.TransferRequest;
import com.manav.ledger.dto.TransferResponse;
import com.manav.ledger.entity.Account;
import com.manav.ledger.entity.LedgerEntry;
import com.manav.ledger.entity.OutboxEvent;
import com.manav.ledger.entity.Transaction;
import com.manav.ledger.enums.EntryType;
import com.manav.ledger.enums.OutboxStatus;
import com.manav.ledger.enums.TransactionStatus;
import com.manav.ledger.exception.InsufficientFundsException;
import com.manav.ledger.exception.ResourceNotFoundException;
import com.manav.ledger.repository.AccountRepository;
import com.manav.ledger.repository.LedgerEntryRepository;
import com.manav.ledger.repository.OutboxRepository;
import com.manav.ledger.repository.TransactionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TransferService {

    private final AccountRepository accountRepository;
    private final TransactionRepository transactionRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final OutboxRepository outboxRepository;

    @Transactional
    public TransferResponse executeTransfer(String idempotencyKey, TransferRequest request) {
        UUID sourceId = request.sourceAccountId();
        UUID targetId = request.targetAccountId();

        if (sourceId.equals(targetId)) {
            throw new IllegalArgumentException("Source and target accounts must be different");
        }

        // 1. Deadlock-free locking: always lock accounts in deterministic UUID order
        UUID firstLockId = sourceId.compareTo(targetId) < 0 ? sourceId : targetId;
        UUID secondLockId = sourceId.compareTo(targetId) < 0 ? targetId : sourceId;

        Account firstAccount = accountRepository.findByIdForUpdate(firstLockId)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found: " + firstLockId));
        Account secondAccount = accountRepository.findByIdForUpdate(secondLockId)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found: " + secondLockId));

        Account sourceAccount = firstAccount.getId().equals(sourceId) ? firstAccount : secondAccount;
        Account targetAccount = firstAccount.getId().equals(targetId) ? firstAccount : secondAccount;

        // 2. Validate balance
        if (sourceAccount.getBalance() < request.amount()) {
            throw new InsufficientFundsException("Insufficient funds in account: " + sourceId);
        }

        // 3. Update balances
        sourceAccount.setBalance(sourceAccount.getBalance() - request.amount());
        targetAccount.setBalance(targetAccount.getBalance() + request.amount());
        accountRepository.saveAll(List.of(sourceAccount, targetAccount));

        // 4. Create Transaction record
        UUID txId = UUID.randomUUID();
        Transaction transaction = Transaction.builder()
                .id(txId)
                .idempotencyKey(idempotencyKey)
                .sourceAccountId(sourceId)
                .targetAccountId(targetId)
                .amount(request.amount())
                .currency(request.currency().toUpperCase())
                .status(TransactionStatus.COMPLETED)
                .build();
        transactionRepository.save(transaction);

        // 5. Append-only Double-Entry Ledger (DEBIT + CREDIT)
        LedgerEntry debitEntry = LedgerEntry.builder()
                .id(UUID.randomUUID())
                .transactionId(txId)
                .accountId(sourceId)
                .entryType(EntryType.DEBIT)
                .amount(request.amount())
                .build();

        LedgerEntry creditEntry = LedgerEntry.builder()
                .id(UUID.randomUUID())
                .transactionId(txId)
                .accountId(targetId)
                .entryType(EntryType.CREDIT)
                .amount(request.amount())
                .build();
        ledgerEntryRepository.saveAll(List.of(debitEntry, creditEntry));

        // 6. Save Outbox Event in the SAME DB transaction (Transactional Outbox Pattern)
        String payload = """
                {"transactionId":"%s","sourceAccountId":"%s","targetAccountId":"%s","amount":%d,"currency":"%s"}
                """.formatted(txId, sourceId, targetId, request.amount(), transaction.getCurrency()).trim();

        OutboxEvent outboxEvent = OutboxEvent.builder()
                .id(UUID.randomUUID())
                .aggregateType("TRANSACTION")
                .aggregateId(txId)
                .eventType("TRANSFER_COMPLETED")
                .payload(payload)
                .status(OutboxStatus.PENDING)
                .retryCount(0)
                .build();
        outboxRepository.save(outboxEvent);

        return TransferResponse.from(transaction);
    }
}
