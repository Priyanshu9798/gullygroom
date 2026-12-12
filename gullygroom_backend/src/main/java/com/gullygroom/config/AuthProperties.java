package com.gullygroom.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Typed authentication, JWT, OTP, cookie, and password policy configuration bound from {@code app.auth.*}.
 */
@Validated
@ConfigurationProperties(prefix = "app.auth")
public record AuthProperties(
        @NotNull @Valid Jwt jwt,
        @NotNull @Valid Refresh refresh,
        @NotNull @Valid Otp otp,
        @NotNull @Valid PasswordReset passwordReset,
        @NotNull @Valid Password password,
        @NotNull @Valid Cookie cookie,
        @NotNull @Valid TrustedProxy trustedProxy,
        @NotNull @Valid AdminBootstrap adminBootstrap
) {
    public record Jwt(
            @NotBlank String issuer,
            @NotBlank String audience,
            @Positive long accessTtlSeconds,
            String privateKeyPem,
            String publicKeyPem
    ) {
    }

    public record Refresh(
            @Positive long ttlSeconds
    ) {
    }

    public record Otp(
            String hmacSecret,
            @Positive long ttlSeconds,
            @Positive long resendCooldownSeconds,
            @Min(1) @Max(10) int maxAttempts,
            boolean returnDevOtpInResponse
    ) {
    }

    public record PasswordReset(
            @Positive long ttlSeconds
    ) {
    }

    public record Password(
            @Min(4) @Max(31) int bcryptStrength
    ) {
    }

    public record Cookie(
            @NotBlank String name,
            @NotBlank String path,
            boolean secure,
            @NotBlank String sameSite
    ) {
    }

    public record TrustedProxy(
            List<String> cidrsOrIps
    ) {
    }

    public record AdminBootstrap(
            boolean enabled,
            String email,
            String password,
            String fullName
    ) {
    }
}
