package com.gullygroom.auth;

import com.gullygroom.notification.DeliveryResult;
import com.gullygroom.notification.EmailMessage;
import com.gullygroom.notification.EmailSender;
import com.gullygroom.notification.SmsMessage;
import com.gullygroom.notification.SmsSender;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * Test double notification adapters that capture OTPs and reset tokens in memory
 * and support simulating provider failures.
 */
@TestConfiguration
public class CapturingNotificationTestConfig {

    private static final Pattern OTP_PATTERN = Pattern.compile("\\b(\\d{6})\\b");
    private static final Pattern RESET_TOKEN_PATTERN =
            Pattern.compile("password:\\s*([A-Za-z0-9_-]{20,})");

    public static class CapturingEmailSender implements EmailSender {
        private final Map<String, String> lastOtpByEmail = new ConcurrentHashMap<>();
        private final Map<String, String> lastResetTokenByEmail = new ConcurrentHashMap<>();
        private volatile boolean failNext = false;
        private volatile EmailMessage lastMessage;

        @Override
        public DeliveryResult send(EmailMessage message) {
            if (failNext) {
                failNext = false;
                throw new RuntimeException("Simulated email provider outage");
            }
            lastMessage = message;
            Matcher otpMatcher = OTP_PATTERN.matcher(message.textBody());
            if (otpMatcher.find()) {
                lastOtpByEmail.put(message.to(), otpMatcher.group(1));
            }
            Matcher resetMatcher = RESET_TOKEN_PATTERN.matcher(message.textBody());
            if (resetMatcher.find()) {
                lastResetTokenByEmail.put(message.to(), resetMatcher.group(1));
            }
            return new DeliveryResult(true, "test-email-id", "test-email");
        }

        public String lastOtp(String email) {
            return lastOtpByEmail.get(email);
        }

        public String lastResetToken(String email) {
            return lastResetTokenByEmail.get(email);
        }

        public void failNextSend() {
            this.failNext = true;
        }

        public EmailMessage lastMessage() {
            return lastMessage;
        }
    }

    public static class CapturingSmsSender implements SmsSender {
        private final Map<String, String> lastOtpByPhone = new ConcurrentHashMap<>();
        private volatile boolean failNext = false;

        @Override
        public DeliveryResult send(SmsMessage message) {
            if (failNext) {
                failNext = false;
                throw new RuntimeException("Simulated SMS provider outage");
            }
            if (message.variables() != null && message.variables().containsKey("otp")) {
                lastOtpByPhone.put(message.toPhoneE164(), message.variables().get("otp"));
            }
            return new DeliveryResult(true, "test-sms-id", "test-sms");
        }

        public String lastOtp(String phoneE164) {
            return lastOtpByPhone.get(phoneE164);
        }

        public void failNextSend() {
            this.failNext = true;
        }
    }

    @Bean
    @Primary
    public CapturingEmailSender capturingEmailSender() {
        return new CapturingEmailSender();
    }

    @Bean
    @Primary
    public CapturingSmsSender capturingSmsSender() {
        return new CapturingSmsSender();
    }
}
