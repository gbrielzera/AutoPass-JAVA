package com.autopass.modules.tag.enums;

public enum TagStatus {
    ACTIVE,
    INACTIVE,
    /** Set by an administrator; only an administrator can lift it. */
    BLOCKED
}
