package com.gullygroom.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "app.notification")
public record NotificationProperties(
        String emailProvider,
        String emailApiKey,
        String emailSenderEmail,
        String emailSenderName,
        String smsProvider,
        String smsApiKey,
        String smsSenderId,
        String smsTemplateId,
        String smsDltEntityId,
        boolean smsEnabled,
        @Valid SmsLimits smsLimits
) {
    public record SmsLimits(
            @Positive @Max(100000) int dailyLimit,
            @Positive @Max(1000000) int monthlyLimit
    ) {
    }
}
