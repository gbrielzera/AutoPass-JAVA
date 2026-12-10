package com.autopass.modules.transaction.enums;

public enum TransactionStatus {
    /** Created and not yet decided; only visible inside the processing transaction. */
    PENDING,
    APPROVED,
    REJECTED,
    /** Reserved for processing failures that must be recorded; plain failures roll back instead. */
    FAILED
}
