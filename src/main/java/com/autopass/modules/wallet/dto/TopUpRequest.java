package com.autopass.modules.wallet.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

/** Simulated top-up: no real payment method is involved. */
public record TopUpRequest(
        @NotNull
        @DecimalMin(value = "0.01", message = "must be at least 0.01")
        @DecimalMax(value = "5000.00", message = "must be at most 5000.00 per top-up")
        @Digits(integer = 4, fraction = 2, message = "must have at most 2 decimal places")
        BigDecimal amount) {
}
