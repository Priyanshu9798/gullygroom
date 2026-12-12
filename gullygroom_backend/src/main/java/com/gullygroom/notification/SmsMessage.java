package com.gullygroom.notification;

import jakarta.validation.constraints.NotBlank;
import java.util.Map;

/**
 * Provider-independent SMS payload contract for Module 02+ OTP and appointment reminders.
 */
public record SmsMessage(
        @NotBlank String toPhoneE164,
        @NotBlank String templateKey,
        Map<String, String> variables,
        @NotBlank String fallbackText
) {
}
