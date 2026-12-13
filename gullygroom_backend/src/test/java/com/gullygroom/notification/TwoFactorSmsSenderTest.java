package com.gullygroom.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.gullygroom.common.exception.ServiceUnavailableException;
import com.gullygroom.config.NotificationProperties;
import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.util.Map;
import org.junit.jupiter.api.Test;

class TwoFactorSmsSenderTest {

    private NotificationProperties properties(boolean enabled, String apiKey) {
        return new NotificationProperties(
                "none", "", "", "GullyGroom",
                "2factor", apiKey, "", "", "", enabled,
                new NotificationProperties.SmsLimits(100, 1000));
    }

    @SuppressWarnings("unchecked")
    private HttpResponse<String> response(int status, String body) {
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(status);
        when(response.body()).thenReturn(body);
        return response;
    }

    @Test
    void sendsApplicationOtpThroughOfficialCustomOtpEndpoint() throws Exception {
        HttpClient client = mock(HttpClient.class);
        HttpResponse<String> response = response(200,
                "{\"Status\":\"Success\",\"Details\":\"Sent\"}");
        when(client.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(response);

        TwoFactorSmsSender sender = new TwoFactorSmsSender(
                properties(true, "test-key"), "https://2factor.in", client);
        DeliveryResult result = sender.send(new SmsMessage(
                "+919826011223",
                "MOBILE_VERIFICATION_OTP",
                Map.of("otp", "123456"),
                "verification code"));

        assertThat(result.accepted()).isTrue();
        assertThat(result.providerName()).isEqualTo("2factor");
    }

    @Test
    void rejectsInvalidCredentialsAndInsufficientBalance() throws Exception {
        HttpClient client = mock(HttpClient.class);
        HttpResponse<String> invalidCredentials = response(401,
                "{\"Status\":\"Error\",\"Details\":\"Invalid API key\"}");
        HttpResponse<String> insufficientBalance = response(402,
                "{\"Status\":\"Error\",\"Details\":\"Insufficient balance\"}");
        when(client.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(invalidCredentials);

        TwoFactorSmsSender sender = new TwoFactorSmsSender(
                properties(true, "bad-key"), "https://2factor.in", client);
        assertThatThrownBy(() -> sender.send(new SmsMessage(
                "+919826011223", "MOBILE_VERIFICATION_OTP",
                Map.of("otp", "123456"), "verification code")))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("credentials");

        when(client.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(insufficientBalance);
        assertThatThrownBy(() -> sender.send(new SmsMessage(
                "+919826011223", "MOBILE_VERIFICATION_OTP",
                Map.of("otp", "123456"), "verification code")))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("balance");
    }

    @Test
    void handlesProviderTimeoutAndDisabledProvider() throws Exception {
        HttpClient client = mock(HttpClient.class);
        when(client.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenThrow(new HttpTimeoutException("timeout"));

        TwoFactorSmsSender sender = new TwoFactorSmsSender(
                properties(true, "test-key"), "https://2factor.in", client);
        assertThatThrownBy(() -> sender.send(new SmsMessage(
                "+919826011223", "MOBILE_VERIFICATION_OTP",
                Map.of("otp", "123456"), "verification code")))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("timed out");

        TwoFactorSmsSender disabled = new TwoFactorSmsSender(
                properties(false, "test-key"), "https://2factor.in", client);
        assertThatThrownBy(() -> disabled.send(new SmsMessage(
                "+919826011223", "MOBILE_VERIFICATION_OTP",
                Map.of("otp", "123456"), "verification code")))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("disabled");
    }

    @Test
    void rejectsIncorrectIndianMobileAndOtp() {
        HttpClient client = mock(HttpClient.class);
        TwoFactorSmsSender sender = new TwoFactorSmsSender(
                properties(true, "test-key"), "https://2factor.in", client);

        assertThatThrownBy(() -> sender.send(new SmsMessage(
                "+919826011223", "MOBILE_VERIFICATION_OTP",
                Map.of("otp", "12AB56"), "verification code")))
                .isInstanceOf(ServiceUnavailableException.class);
        assertThatThrownBy(() -> sender.send(new SmsMessage(
                "+442079460123", "MOBILE_VERIFICATION_OTP",
                Map.of("otp", "123456"), "verification code")))
                .isInstanceOf(ServiceUnavailableException.class);
    }
}
