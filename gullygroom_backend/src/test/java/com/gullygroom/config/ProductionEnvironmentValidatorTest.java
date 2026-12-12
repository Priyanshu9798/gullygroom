package com.gullygroom.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class ProductionEnvironmentValidatorTest {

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

        ProductionEnvironmentValidator validator = new ProductionEnvironmentValidator(env, cors);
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

        assertThatThrownBy(() -> new ProductionEnvironmentValidator(env, validCors).validate())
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

        assertThatThrownBy(() -> new ProductionEnvironmentValidator(env, wildcardCors).validate())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("CORS_ALLOWED_ORIGINS");
    }
}
