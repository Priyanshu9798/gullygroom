package com.gullygroom.notification;

import com.gullygroom.common.exception.ServiceUnavailableException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TestEmailRecipientsTest {
    @Test void exactAddressesOnlyAndInvalidListsFailClosed() {
        var policy = new TestEmailRecipients(" first@example.invalid, Second@example.invalid ");
        assertTrue(policy.restricted());
        assertTrue(policy.allows("FIRST@example.invalid"));
        assertTrue(policy.allows("second@example.invalid"));
        assertFalse(policy.allows("first@example.invalid.attacker.test"));
        assertFalse(policy.allows("unapproved@example.invalid"));
        assertThrows(IllegalArgumentException.class, () -> new TestEmailRecipients("first@example.invalid,"));
    }

    @Test void brevoRejectsUnapprovedRecipientBeforeAnyProviderRequest() {
        var sender = new BrevoEmailSender("unused-test-key", "sender@example.invalid", "GullyGroom",
                "approved@example.invalid");
        assertThrows(ServiceUnavailableException.class,
                () -> sender.send(new EmailMessage("other@example.invalid", "Test", "<p>Test</p>", "Test")));
    }
}
