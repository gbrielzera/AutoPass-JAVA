package com.autopass.modules.transaction.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

/**
 * Charge requested by a partner when a tagged vehicle uses its service.
 */
public record ChargeRequest(
        @NotBlank
        @Pattern(regexp = "^[A-Za-z0-9-]{6,40}$", message = "must have 6 to 40 letters, digits or hyphens")
        String tagCode,
        @NotNull
        @DecimalMin(value = "0.01", message = "must be at least 0.01")
        @DecimalMax(value = "10000.00", message = "must be at most 10000.00")
        @Digits(integer = 5, fraction = 2, message = "must have at most 2 decimal places")
        BigDecimal amount,
        @Size(max = 200) String description,
        /** The partner's own identifier of the event being charged (e.g. one toll passage). */
        @NotBlank @Size(max = 80) String externalReference) {

    public String normalizedTagCode() {
        return tagCode.trim().toUpperCase(Locale.ROOT);
    }

    public BigDecimal normalizedAmount() {
        return amount.setScale(2, RoundingMode.UNNECESSARY);
    }

    public String normalizedDescription() {
        return description == null ? "" : description.trim();
    }

    public String normalizedReference() {
        return externalReference.trim();
    }
}
