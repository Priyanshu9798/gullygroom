package com.gullygroom.config;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Application-level metadata configuration bound from {@code app.*}.
 */
@Validated
@ConfigurationProperties(prefix = "app")
public record AppProperties(
        @NotBlank(message = "app.name must not be blank") String name,
        @NotBlank(message = "app.api-version must not be blank") String apiVersion
) {
}
