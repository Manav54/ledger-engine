package com.manav.ledger.controller;

import com.manav.ledger.dto.TransferRequest;
import com.manav.ledger.dto.TransferResponse;
import com.manav.ledger.entity.LedgerEntry;
import com.manav.ledger.repository.LedgerEntryRepository;
import com.manav.ledger.service.IdempotencyService;
import com.manav.ledger.service.TransferService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class TransferController {

    private final TransferService transferService;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final IdempotencyService idempotencyService;


    @PostMapping("/transfers")
    public ResponseEntity<TransferResponse> transfer(@RequestHeader("Idempotency-Key") String idempotencyKey, @Valid @RequestBody TransferRequest request) {
        TransferResponse response = idempotencyService.processTransfer(idempotencyKey, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/accounts/{accountId}/ledger")
    public ResponseEntity<List<LedgerEntry>> getAccountLedger(@PathVariable UUID accountId) {
        return ResponseEntity.ok(ledgerEntryRepository.findByAccountIdOrderByCreatedAtDesc(accountId));
    }
}
