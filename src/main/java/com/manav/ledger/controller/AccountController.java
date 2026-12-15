package com.manav.ledger.controller;

import com.manav.ledger.dto.AccountResponse;
import com.manav.ledger.dto.CreateAccountRequest;
import com.manav.ledger.entity.Account;
import com.manav.ledger.exception.ResourceNotFoundException;
import com.manav.ledger.repository.AccountRepository;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/accounts")
@RequiredArgsConstructor
public class AccountController {

    private final AccountRepository accountRepository;

    @PostMapping
    public ResponseEntity<AccountResponse> createAccount(@Valid @RequestBody CreateAccountRequest request) {
        Account account = Account.builder()
                .id(UUID.randomUUID())
                .ownerName(request.ownerName())
                .currency(request.currency().toUpperCase())
                .balance(request.initialBalance())
                .build();

        Account saved = accountRepository.save(account);
        return ResponseEntity.status(HttpStatus.CREATED).body(AccountResponse.from(saved));
    }

    @GetMapping("/{id}")
    public ResponseEntity<AccountResponse> getAccount(@PathVariable UUID id) {
        Account account = accountRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found: " + id));
        return ResponseEntity.ok(AccountResponse.from(account));
    }
}
