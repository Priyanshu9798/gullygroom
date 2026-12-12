package com.gullygroom.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Configurable Redis rate-limiting policies bound from {@code app.rate-limit.*}.
 */
@Validated
@ConfigurationProperties(prefix = "app.rate-limit")
public record RateLimitProperties(
        boolean enabled,
        @NotNull @Valid Map<String, LimitRule> rules
) {
    public record LimitRule(
            @Positive int maxRequests,
            @Positive long windowSeconds
    ) {
    }

    public LimitRule ruleFor(String key) {
        return rules.getOrDefault(key, new LimitRule(20, 60));
    }
}
