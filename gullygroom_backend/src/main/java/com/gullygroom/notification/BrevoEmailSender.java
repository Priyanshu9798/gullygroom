package com.gullygroom.notification;

import com.gullygroom.common.exception.ServiceUnavailableException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import tools.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("prod")
@ConditionalOnProperty(name = "app.notification.email-provider", havingValue = "brevo")
public class BrevoEmailSender implements EmailSender {

    private static final Logger log = LoggerFactory.getLogger(BrevoEmailSender.class);

    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();
    private final String apiKey;
    private final String senderEmail;
    private final String senderName;
    private final TestEmailRecipients testRecipients;

    public BrevoEmailSender(
            @Value("${app.notification.email-api-key}") String apiKey,
            @Value("${app.notification.email-sender-email}") String senderEmail,
            @Value("${app.notification.email-sender-name:GullyGroom}") String senderName,
            @Value("${EMAIL_TEST_RECIPIENT_ALLOWLIST:}") String testRecipientAllowlist
    ) {
        this.apiKey = apiKey;
        this.senderEmail = senderEmail;
        this.senderName = senderName;
        this.testRecipients = new TestEmailRecipients(testRecipientAllowlist);
        if (apiKey.isBlank() || senderEmail.isBlank()) {
            throw new IllegalStateException("Brevo email provider requires API key and sender email.");
        }
    }

    @Override
    public DeliveryResult send(EmailMessage message) {
        if (!testRecipients.allows(message.to())) {
            throw new ServiceUnavailableException("Email recipient is outside the controlled test list.");
        }
        String json = """
                {"sender":{"name":"%s","email":"%s"},"to":[{"email":"%s"}],
                "subject":"%s","htmlContent":"%s","textContent":"%s"}
                """.formatted(
                escape(senderName), escape(senderEmail), escape(message.to()),
                escape(message.subject()), escape(message.htmlBody()), escape(message.textBody()));
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("https://api.brevo.com/v3/smtp/email"))
                .timeout(Duration.ofSeconds(10))
                .header("api-key", apiKey)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build();
        try {
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                String providerId = null;
                try {
                    providerId = new ObjectMapper().readTree(response.body()).path("messageId").asString(null);
                } catch (RuntimeException missingId) {
                    log.warn("Brevo accepted email without a readable message identifier");
                }
                return new DeliveryResult(true, providerId, "brevo");
            }
            log.warn("Brevo rejected an email request [status={}]", response.statusCode());
            throw new ServiceUnavailableException("Email delivery provider temporarily rejected the message.");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.warn("Brevo email request was interrupted");
            throw new ServiceUnavailableException("Email delivery provider is unavailable.");
        } catch (Exception ex) {
            if (ex instanceof ServiceUnavailableException serviceUnavailable) throw serviceUnavailable;
            log.error("Brevo email request failed [exceptionType={}]",
                    ex.getClass().getSimpleName());
            throw new ServiceUnavailableException("Email delivery provider is unavailable.");
        }
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r");
    }
}
