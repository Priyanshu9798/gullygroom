package com.gullygroom.notification;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Non-sending development/test SMS adapter. Never logs phone numbers, OTPs, or message bodies.
 */
@Component
@Profile("!prod")
@ConditionalOnMissingBean(SmsSender.class)
public class LoggingSmsSender implements SmsSender {

    private static final Logger log = LoggerFactory.getLogger(LoggingSmsSender.class);

    @Override
    public DeliveryResult send(SmsMessage message) {
        String id = "dev-sms-" + UUID.randomUUID();
        log.info("Simulated SMS dispatch [provider=dev-console, messageId={}, templateKey={}]",
                id, message.templateKey());
        return new DeliveryResult(true, id, "dev-console");
    }
}
