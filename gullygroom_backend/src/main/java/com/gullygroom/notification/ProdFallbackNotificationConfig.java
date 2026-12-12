package com.gullygroom.notification;

import com.gullygroom.common.exception.ServiceUnavailableException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * Ensures production never silently succeeds with simulated logging adapters when real
 * email or SMS providers have not been configured.
 */
@Configuration
@Profile("prod")
public class ProdFallbackNotificationConfig {

    @Bean
    @ConditionalOnMissingBean(EmailSender.class)
    public EmailSender unconfiguredProdEmailSender() {
        return message -> {
            throw new ServiceUnavailableException(
                    "Email delivery provider is not configured for production.");
        };
    }

    @Bean
    @ConditionalOnMissingBean(SmsSender.class)
    public SmsSender unconfiguredProdSmsSender() {
        return message -> {
            throw new ServiceUnavailableException(
                    "SMS delivery provider is not configured for production.");
        };
    }
}
