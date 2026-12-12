package com.gullygroom.notification;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Non-sending development/test email adapter. Never logs bodies, tokens, or OTPs.
 */
@Component
@Profile("!prod")
@ConditionalOnMissingBean(EmailSender.class)
public class LoggingEmailSender implements EmailSender {

    private static final Logger log = LoggerFactory.getLogger(LoggingEmailSender.class);

    @Override
    public DeliveryResult send(EmailMessage message) {
        String id = "dev-email-" + UUID.randomUUID();
        log.info("Simulated email dispatch [provider=dev-console, messageId={}, subject={}]",
                id, message.subject());
        return new DeliveryResult(true, id, "dev-console");
    }
}
