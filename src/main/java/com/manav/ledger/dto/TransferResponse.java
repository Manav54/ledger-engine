package com.manav.ledger.dto;

import com.manav.ledger.entity.Transaction;
import com.manav.ledger.enums.TransactionStatus;

import java.time.Instant;
import java.util.UUID;

public record TransferResponse(
        UUID transactionId,
        String idempotencyKey,
        UUID sourceAccountId,
        UUID targetAccountId,
        Long amount,
        String currency,
        TransactionStatus status,
        Instant createdAt
) {
    public static TransferResponse from(Transaction tx) {
        return new TransferResponse(
                tx.getId(),
                tx.getIdempotencyKey(),
                tx.getSourceAccountId(),
                tx.getTargetAccountId(),
                tx.getAmount(),
                tx.getCurrency(),
                tx.getStatus(),
                tx.getCreatedAt()
        );
    }
}
