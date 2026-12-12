package com.gullygroom.user;

/**
 * Lifecycle state of a user account, kept distinct from verification flags.
 */
public enum AccountStatus {
    PENDING_VERIFICATION,
    ACTIVE,
    SUSPENDED,
    BANNED,
    DELETED
}
