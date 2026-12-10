package com.autopass.modules.transaction.dto;

import com.autopass.modules.transaction.entity.Transaction;
import com.autopass.modules.transaction.enums.RejectionReason;
import com.autopass.modules.transaction.enums.TransactionStatus;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Charge outcome. Deliberately limited to what a partner needs: no wallet, balance or owner data.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TransactionResponse(Long id, String externalReference, Long partnerId, String partnerName,
                                  String tagCode, BigDecimal amount, String description,
                                  TransactionStatus status, RejectionReason rejectionReason, String message,
                                  Instant createdAt, Instant processedAt) {

    public static TransactionResponse from(Transaction t) {
        RejectionReason reason = t.getRejectionReason();
        return new TransactionResponse(t.getId(), t.getExternalReference(), t.getPartner().getId(),
                t.getPartner().getName(), t.getTagCode(), t.getAmount(), t.getDescription(), t.getStatus(),
                reason, reason == null ? null : reason.message(), t.getCreatedAt(), t.getProcessedAt());
    }
}
