package com.gullygroom.auth;

@FunctionalInterface
public interface ProvisioningPasswordReader {
    char[] readPassword();
}
