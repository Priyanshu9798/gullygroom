package com.gullygroom.notification;

import com.gullygroom.common.exception.ServiceUnavailableException;
import com.gullygroom.config.NotificationProperties;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * 2Factor custom-OTP delivery adapter.
 *
 * The application retains ownership of OTP generation and HMAC verification. 2Factor receives
 * the already-generated OTP and is used only as an SMS transport.
 */
@Component
@Profile("prod")
@ConditionalOnProperty(name = "app.notification.sms-provider", havingValue = "2factor")
public class TwoFactorSmsSender implements SmsSender {

    private static final Logger log = LoggerFactory.getLogger(TwoFactorSmsSender.class);

    private final HttpClient httpClient;
    private final NotificationProperties properties;
    private final String baseUrl;

    public TwoFactorSmsSender(NotificationProperties properties) {
        this(properties, "https://2factor.in",
                HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(5))
                        .build());
    }

    TwoFactorSmsSender(
            NotificationProperties properties,
            String baseUrl,
            HttpClient httpClient
    ) {
        this.properties = properties;
        this.baseUrl = baseUrl;
        this.httpClient = httpClient;
    }

    @Override
    public DeliveryResult send(SmsMessage message) {
        if (!properties.smsEnabled()) {
            throw new ServiceUnavailableException("SMS mobile verification is currently disabled.");
        }
        if (properties.smsApiKey() == null || properties.smsApiKey().isBlank()) {
            throw new ServiceUnavailableException("SMS provider credentials are not configured.");
        }
        if (!message.toPhoneE164().startsWith("+91")
                || message.variables() == null
                || !message.variables().containsKey("otp")) {
            throw new ServiceUnavailableException("SMS provider rejected the mobile verification request.");
        }

        String nationalNumber = message.toPhoneE164().substring(3);
        String otp = message.variables().get("otp");
        if (!nationalNumber.matches("[6-9][0-9]{9}") || !otp.matches("[0-9]{6}")) {
            throw new ServiceUnavailableException("SMS provider rejected the mobile verification request.");
        }

        URI uri = URI.create(baseUrl + "/API/V1/"
                + encodePath(properties.smsApiKey())
                + "/SMS/" + nationalNumber + "/" + otp);
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(10))
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();

        try {
            HttpResponse<String> response = httpClient.send(
                    request, HttpResponse.BodyHandlers.ofString());
            int status = response.statusCode();
            String body = response.body();
            if (status == 401 || status == 403) {
                throw new ServiceUnavailableException("SMS provider credentials are invalid.");
            }
            if (status == 402) {
                throw new ServiceUnavailableException("SMS provider balance is insufficient.");
            }
            if (status == 429) {
                throw new ServiceUnavailableException("SMS provider rate limit exceeded.");
            }
            if (status < 200 || status >= 300) {
                throw new ServiceUnavailableException("SMS provider rejected the verification message.");
            }
            if (body == null
                    || body.toLowerCase().contains("insufficient")
                    || body.toLowerCase().contains("invalid api")
                    || body.toLowerCase().contains("error")) {
                throw new ServiceUnavailableException("SMS provider rejected the verification message.");
            }
            return new DeliveryResult(
                    true,
                    "2factor",
                    "2factor");
        } catch (java.net.http.HttpTimeoutException ex) {
            log.error("2Factor SMS provider timed out");
            throw new ServiceUnavailableException("SMS provider timed out. Please retry shortly.");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.error("2Factor SMS provider request interrupted");
            throw new ServiceUnavailableException("SMS provider is temporarily unavailable.");
        } catch (java.io.IOException ex) {
            log.error("2Factor SMS provider transport failure");
            throw new ServiceUnavailableException("SMS provider is temporarily unavailable.");
        }
    }

    private static String encodePath(String value) {
        return value.replace("/", "").replace("?", "").replace("#", "");
    }
}
