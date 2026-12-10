package com.autopass.modules.user.enums;

public enum Role {
    DRIVER,
    ADMIN,
    /** Never stored for users: carried only by access tokens issued to integrated partners. */
    PARTNER
}
