package com.gullygroom.user;

/**
 * Global platform authorization roles.
 */
public enum UserRole {
    CUSTOMER,
    OWNER,
    STAFF,
    ADMIN;

    public boolean isPubliclyRegistrable() {
        return this == CUSTOMER || this == OWNER || this == STAFF;
    }
}
