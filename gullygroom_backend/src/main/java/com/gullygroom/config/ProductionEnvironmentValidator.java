package com.gullygroom.config;

import jakarta.annotation.PostConstruct;
import java.nio.charset.StandardCharsets;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Enforces strict production startup invariants so misconfigured deployments fail fast.
 */
@Component
@Profile("prod")
public class ProductionEnvironmentValidator {

    private final Environment environment;
    private final CorsProperties corsProperties;
    private final AuthProperties authProperties;

    public ProductionEnvironmentValidator(
            Environment environment,
            CorsProperties corsProperties,
            AuthProperties authProperties
    ) {
        this.environment = environment;
        this.corsProperties = corsProperties;
        this.authProperties = authProperties;
    }

    @PostConstruct
    void validate() {
        String dbUrl = environment.getProperty("spring.datasource.url");
        if (!StringUtils.hasText(dbUrl) || !dbUrl.startsWith("jdbc:postgresql://")) {
            throw new IllegalStateException(
                    "Invalid or missing DB_URL in prod profile: must be a jdbc:postgresql:// connection string.");
        }

        String dbUser = environment.getProperty("spring.datasource.username");
        String dbPassword = environment.getProperty("spring.datasource.password");
        if (!StringUtils.hasText(dbUser) || !StringUtils.hasText(dbPassword)) {
            throw new IllegalStateException(
                    "Missing DB_USERNAME or DB_PASSWORD in prod profile.");
        }

        String redisHost = environment.getProperty("spring.data.redis.host");
        String redisPassword = environment.getProperty("spring.data.redis.password");
        if (!StringUtils.hasText(redisHost) || !StringUtils.hasText(redisPassword)) {
            throw new IllegalStateException(
                    "Missing REDIS_HOST or REDIS_PASSWORD in prod profile: managed Redis must require authentication.");
        }

        boolean hasWildcardOrigin = corsProperties.allowedOrigins().stream()
                .anyMatch(origin -> !StringUtils.hasText(origin) || "*".equals(origin.trim()));
        if (hasWildcardOrigin) {
            throw new IllegalStateException(
                    "Invalid CORS_ALLOWED_ORIGINS in prod profile: wildcard or blank origins are prohibited.");
        }

        if (!StringUtils.hasText(authProperties.jwt().privateKeyPem())
                || !StringUtils.hasText(authProperties.jwt().publicKeyPem())) {
            throw new IllegalStateException(
                    "Missing JWT_PRIVATE_KEY_PEM or JWT_PUBLIC_KEY_PEM in prod profile.");
        }

        String otpSecret = authProperties.otp().hmacSecret();
        if (!StringUtils.hasText(otpSecret)
                || otpSecret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException(
                    "Invalid or missing OTP_HMAC_SECRET in prod profile: must be at least 32 bytes.");
        }

        if (authProperties.otp().returnDevOtpInResponse()) {
            throw new IllegalStateException(
                    "app.auth.otp.return-dev-otp-in-response must be false in prod profile.");
        }

        if (!authProperties.cookie().secure()) {
            throw new IllegalStateException(
                    "AUTH_COOKIE_SECURE must be true in prod profile.");
        }
    }
}
