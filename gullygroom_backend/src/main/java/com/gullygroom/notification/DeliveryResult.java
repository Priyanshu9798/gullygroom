package com.gullygroom.notification;

/**
 * Result returned by notification provider adapters.
 */
public record DeliveryResult(
        boolean accepted,
        String providerMessageId,
        String providerName
) {
}
