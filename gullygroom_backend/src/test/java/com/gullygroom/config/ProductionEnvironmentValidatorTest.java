package com.gullygroom.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class ProductionEnvironmentValidatorTest {

    private static AuthProperties validAuthProps() {
        return new AuthProperties(
                new AuthProperties.Jwt("https://api.gullygroom.in", "gullygroom-web", 900,
                        "-----BEGIN PRIVATE KEY-----\nMIIE...\n-----END PRIVATE KEY-----",
                        "-----BEGIN PUBLIC KEY-----\nMIIB...\n-----END PUBLIC KEY-----"),
                new AuthProperties.Refresh(604800),
                new AuthProperties.Otp("0123456789abcdef0123456789abcdef", 300, 60, 5, false),
                new AuthProperties.PasswordReset(900),
                new AuthProperties.Password(12),
                new AuthProperties.Cookie("gg_refresh_token", "/api/v1/auth", true, "Lax"),
                new AuthProperties.TrustedProxy(List.of("127.0.0.1")),
                new AuthProperties.AdminBootstrap(false, "", "", ""));
    }

    @Test
    void passesWhenAllProductionInvariantsAreSatisfied() {
        MockEnvironment env = new MockEnvironment()
                .withProperty("spring.datasource.url", "jdbc:postgresql://db.example.com:5432/gullygroom")
                .withProperty("spring.datasource.username", "gullygroom_prod")
                .withProperty("spring.datasource.password", "strong-secret")
                .withProperty("spring.data.redis.host", "redis.example.com")
                .withProperty("spring.data.redis.password", "strong-redis-secret");

        CorsProperties cors = new CorsProperties(
                List.of("https://gullygroom.in"),
                List.of("GET", "POST"),
                List.of("Authorization", "Content-Type"),
                List.of("X-Correlation-Id"),
                true,
                3600);

        ProductionEnvironmentValidator validator =
                new ProductionEnvironmentValidator(env, cors, validAuthProps());
        assertThatCode(validator::validate).doesNotThrowAnyException();
    }

    @Test
    void failsFastOnWildcardCorsOrMissingSecrets() {
        MockEnvironment env = new MockEnvironment()
                .withProperty("spring.datasource.url", "jdbc:postgresql://db.example.com:5432/gullygroom")
                .withProperty("spring.datasource.username", "gullygroom_prod")
                .withProperty("spring.datasource.password", "strong-secret")
                .withProperty("spring.data.redis.host", "redis.example.com")
                .withProperty("spring.data.redis.password", "");

        CorsProperties validCors = new CorsProperties(
                List.of("https://gullygroom.in"),
                List.of("GET"),
                List.of("Content-Type"),
                List.of(),
                true,
                3600);

        assertThatThrownBy(() -> new ProductionEnvironmentValidator(env, validCors, validAuthProps()).validate())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("REDIS_PASSWORD");

        env.setProperty("spring.data.redis.password", "strong-redis-secret");
        CorsProperties wildcardCors = new CorsProperties(
                List.of("*"),
                List.of("GET"),
                List.of("Content-Type"),
                List.of(),
                true,
                3600);

        assertThatThrownBy(() -> new ProductionEnvironmentValidator(env, wildcardCors, validAuthProps()).validate())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("CORS_ALLOWED_ORIGINS");
    }
}
