package com.manav.ledger.service;

import com.manav.ledger.dto.TransferRequest;
import com.manav.ledger.dto.TransferResponse;
import com.manav.ledger.entity.IdempotencyRecord;
import com.manav.ledger.enums.IdempotencyStatus;
import com.manav.ledger.exception.IdempotencyConflictException;
import com.manav.ledger.repository.IdempotencyRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper; // Note: Agar red aaye toh com.fasterxml.jackson.databind.ObjectMapper import kar lena

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class IdempotencyService {

    private final IdempotencyRepository idempotencyRepository;
    private final TransferService transferService;
    private final ObjectMapper objectMapper;

    public TransferResponse processTransfer(String idempotencyKey, TransferRequest request) {
        String requestHash = computeHash(request);

        // 1. Check if key already exists
        Optional<IdempotencyRecord> existingOpt = idempotencyRepository.findById(idempotencyKey);
        if (existingOpt.isPresent()) {
            return handleExistingRecord(existingOpt.get(), requestHash);
        }

        // 2. Lock the key by inserting IN_PROGRESS record
        IdempotencyRecord record = IdempotencyRecord.builder()
                .idempotencyKey(idempotencyKey)
                .requestHash(requestHash)
                .status(IdempotencyStatus.IN_PROGRESS)
                .expiresAt(Instant.now().plus(24, ChronoUnit.HOURS))
                .build();

        try {
            idempotencyRepository.saveAndFlush(record);
        } catch (DataIntegrityViolationException ex) {
            // Concurrent request inserted the same key milliseconds ago
            throw new IdempotencyConflictException("Request with this Idempotency-Key is already in progress");
        }

        // 3. Execute actual transfer and cache response
        try {
            TransferResponse response = transferService.executeTransfer(idempotencyKey, request);

            record.setStatus(IdempotencyStatus.COMPLETED);
            record.setResponseCode(201);
            record.setResponseBody(objectMapper.writeValueAsString(response));
            idempotencyRepository.save(record);

            return response;
        } catch (Exception ex) {
            // Rollback lock if transfer failed (e.g., insufficient funds) so client can fix/retry
            idempotencyRepository.deleteById(idempotencyKey);
            throw ex;
        }
    }

    private TransferResponse handleExistingRecord(IdempotencyRecord existing, String requestHash) {
        if (!existing.getRequestHash().equals(requestHash)) {
            throw new IdempotencyConflictException("Idempotency-Key reused with a different request payload");
        }
        if (existing.getStatus() == IdempotencyStatus.IN_PROGRESS) {
            throw new IdempotencyConflictException("Request with this Idempotency-Key is currently in progress");
        }
        try {
            return objectMapper.readValue(existing.getResponseBody(), TransferResponse.class);
        } catch (Exception e) {
            throw new RuntimeException("Failed to deserialize cached idempotent response", e);
        }
    }

    private String computeHash(TransferRequest req) {
        try {
            String raw = req.sourceAccountId() + "|" + req.targetAccountId() + "|" + req.amount() + "|" + req.currency().toUpperCase();
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (Exception e) {
            throw new RuntimeException("Failed to hash request", e);
        }
    }
}
