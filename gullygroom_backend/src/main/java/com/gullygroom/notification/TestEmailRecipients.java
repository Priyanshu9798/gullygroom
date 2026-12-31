package com.gullygroom.notification;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/** Optional exact-recipient guard for controlled Development email acceptance. */
public final class TestEmailRecipients {
    private final Set<String> addresses;

    public TestEmailRecipients(String csv) {
        if (csv == null || csv.isBlank()) {
            addresses = Set.of();
            return;
        }
        addresses = Arrays.stream(csv.split(",", -1))
                .map(String::strip)
                .map(value -> value.toLowerCase(Locale.ROOT))
                .collect(Collectors.toUnmodifiableSet());
        if (addresses.stream().anyMatch(value -> !value.matches("^[^@\\s,]+@[^@\\s,]+\\.[^@\\s,]+$"))) {
            throw new IllegalArgumentException("Invalid controlled email recipient list.");
        }
    }

    public boolean restricted() { return !addresses.isEmpty(); }

    public boolean allows(String address) {
        return !restricted() || (address != null && addresses.contains(address.strip().toLowerCase(Locale.ROOT)));
    }
}
