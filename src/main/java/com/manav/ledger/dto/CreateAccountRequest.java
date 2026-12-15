package com.manav.ledger.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record CreateAccountRequest(
        @NotBlank(message = "Owner name is required")
        String ownerName,

        @NotBlank(message = "Currency is required")
        String currency,

        @NotNull(message = "Initial balance is required")
        @Min(value = 0, message = "Initial balance cannot be negative")
        Long initialBalance // in paise/cents
) {}
