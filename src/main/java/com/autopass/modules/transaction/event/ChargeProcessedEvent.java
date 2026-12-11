package com.autopass.modules.transaction.event;

import com.autopass.modules.transaction.enums.RejectionReason;
import com.autopass.modules.transaction.enums.TransactionStatus;

import java.math.BigDecimal;

/**
 * Published once a charge has been decided (approved or rejected) for a known vehicle owner.
 * Listeners must react only after the database transaction commits.
 */
public record ChargeProcessedEvent(Long transactionId, Long userId, TransactionStatus status,
                                   RejectionReason rejectionReason, BigDecimal amount, String partnerName) {
}
