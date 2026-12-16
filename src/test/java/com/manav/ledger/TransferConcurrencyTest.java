package com.manav.ledger;

import com.manav.ledger.dto.TransferRequest;
import com.manav.ledger.entity.Account;
import com.manav.ledger.repository.AccountRepository;
import com.manav.ledger.repository.LedgerEntryRepository;
import com.manav.ledger.service.IdempotencyService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest
class TransferConcurrencyTest {

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private LedgerEntryRepository ledgerEntryRepository;

    @Autowired
    private IdempotencyService idempotencyService;

    @Test
    void shouldHandle100BidirectionalConcurrentTransfersWithoutDeadlock() throws InterruptedException {
        // 1. Setup 2 accounts with 10,00,000 paise (₹10,000) each
        Account accountA = accountRepository.save(Account.builder()
                .id(UUID.randomUUID())
                .ownerName("Stress-User-A")
                .currency("INR")
                .balance(1_000_000L)
                .build());

        Account accountB = accountRepository.save(Account.builder()
                .id(UUID.randomUUID())
                .ownerName("Stress-User-B")
                .currency("INR")
                .balance(1_000_000L)
                .build());

        int totalTransfers = 100; // 50 A->B and 50 B->A
        long transferAmount = 1_000L;

        ExecutorService executor = Executors.newFixedThreadPool(20);
        CountDownLatch readyLatch = new CountDownLatch(totalTransfers);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(totalTransfers);

        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger failureCount = new AtomicInteger(0);

        for (int i = 0; i < totalTransfers; i++) {
            final int index = i;
            executor.submit(() -> {
                try {
                    readyLatch.countDown();
                    startLatch.await(); // All threads fire simultaneously

                    boolean aToB = (index % 2 == 0);
                    UUID source = aToB ? accountA.getId() : accountB.getId();
                    UUID target = aToB ? accountB.getId() : accountA.getId();

                    TransferRequest req = new TransferRequest(source, target, transferAmount, "INR");
                    idempotencyService.processTransfer("stress-key-" + UUID.randomUUID(), req);
                    successCount.incrementAndGet();
                } catch (Exception e) {
                    failureCount.incrementAndGet();
                    e.printStackTrace();
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        // Wait until worker pool is ready, then fire!
        long startTime = System.currentTimeMillis();
        startLatch.countDown();
        doneLatch.await();
        long elapsedMs = System.currentTimeMillis() - startTime;
        executor.shutdown();

        // 2. Verify zero deadlocks, zero failures, and exact money conservation
        Account updatedA = accountRepository.findById(accountA.getId()).orElseThrow();
        Account updatedB = accountRepository.findById(accountB.getId()).orElseThrow();

        System.out.printf("Stress Test Completed: %d transfers in %d ms | Success: %d | Failures: %d%n",
                totalTransfers, elapsedMs, successCount.get(), failureCount.get());

        assertEquals(0, failureCount.get(), "Expected zero failures/deadlocks");
        assertEquals(totalTransfers, successCount.get(), "All 100 transfers must succeed");
        assertEquals(1_000_000L, updatedA.getBalance(), "Account A balance must remain 1,000,000");
        assertEquals(1_000_000L, updatedB.getBalance(), "Account B balance must remain 1,000,000");
        assertEquals(100, ledgerEntryRepository.findByAccountIdOrderByCreatedAtDesc(accountA.getId()).size());
        assertEquals(100, ledgerEntryRepository.findByAccountIdOrderByCreatedAtDesc(accountB.getId()).size());
    }
}
