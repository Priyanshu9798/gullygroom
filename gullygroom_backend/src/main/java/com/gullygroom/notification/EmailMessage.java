package com.gullygroom.notification;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

/**
 * Provider-independent email payload contract for Module 02+ verification and notifications.
 */
public record EmailMessage(
        @NotBlank @Email String to,
        @NotBlank String subject,
        @NotBlank String htmlBody,
        @NotBlank String textBody
) {
}
