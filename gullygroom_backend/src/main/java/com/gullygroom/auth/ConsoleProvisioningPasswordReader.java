package com.gullygroom.auth;

import org.springframework.stereotype.Component;

@Component
public class ConsoleProvisioningPasswordReader implements ProvisioningPasswordReader {
    @Override
    public char[] readPassword() {
        if (System.console() == null) {
            throw new IllegalStateException("Interactive console input is required; password was not accepted.");
        }
        char[] password = System.console().readPassword("Synthetic admin password (not echoed): ");
        if (password == null) {
            throw new IllegalStateException("Password input was cancelled; password was not accepted.");
        }
        return password;
    }
}
