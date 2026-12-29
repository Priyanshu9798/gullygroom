package com.gullygroom.notification;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class GullyGroomEmailTemplatesTest {
    @Test void rendersBrandedHtmlAndPlainTextWithEscapedValues() {
        var mail = GullyGroomEmailTemplates.message(
            "customer@example.invalid", "Appointment confirmed", "Your appointment is confirmed",
            "Salon <script>alert('x')</script>\n30 December 2026", "View appointment",
            "https://example.invalid/account/bookings/123");
        assertTrue(mail.htmlBody().contains("Gully<span"));
        assertTrue(mail.htmlBody().contains("#C43F0C"));
        assertTrue(mail.htmlBody().contains("&lt;script&gt;"));
        assertFalse(mail.htmlBody().contains("<script>"));
        assertTrue(mail.textBody().contains("Salon <script>alert('x')</script>"));
        assertTrue(mail.textBody().contains("https://example.invalid/account/bookings/123"));
        assertFalse(mail.htmlBody().contains("<img"));
    }

    @Test void rejectsHeaderInjectionAndUnsafeActionUrls() {
        assertThrows(IllegalArgumentException.class, () -> GullyGroomEmailTemplates.message(
            "a@example.invalid\r\nBcc: bad@example.invalid", "Hello", "Hello", "Body", null, null));
        assertThrows(IllegalArgumentException.class, () -> GullyGroomEmailTemplates.message(
            "a@example.invalid", "Hello\nBcc: bad", "Hello", "Body", null, null));
        assertThrows(IllegalArgumentException.class, () -> GullyGroomEmailTemplates.message(
            "a@example.invalid", "Hello", "Hello", "Body", "Open", "javascript:alert(1)"));
        assertThrows(IllegalArgumentException.class, () -> GullyGroomEmailTemplates.message(
            "a@example.invalid", "Hello", "Hello", "Body", "Open", "https://user:pass@example.invalid/"));
    }

    @Test void actionAndUrlMustBeProvidedTogether() {
        assertThrows(IllegalArgumentException.class, () -> GullyGroomEmailTemplates.message(
            "a@example.invalid", "Hello", "Hello", "Body", "Open", null));
    }
}
