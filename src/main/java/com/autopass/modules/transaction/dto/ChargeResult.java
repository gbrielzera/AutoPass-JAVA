package com.autopass.modules.transaction.dto;

/**
 * Outcome of a charge call; {@code replayed} is true when it was answered from a previous request
 * with the same idempotency key instead of being processed again.
 */
public record ChargeResult(TransactionResponse transaction, boolean replayed) {
}
