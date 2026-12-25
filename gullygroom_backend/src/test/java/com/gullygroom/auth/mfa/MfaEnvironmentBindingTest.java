package com.gullygroom.auth.mfa;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.support.PropertySourcesPlaceholderConfigurer;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class MfaEnvironmentBindingTest {

    @Test
    void resolvesMfaEnvironmentKey() {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.getEnvironment().getPropertySources().replace(
                StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
                new SystemEnvironmentPropertySource(
                    "testEnvironment",
                    Map.of("MFA_ENCRYPTION_KEY",
                        "test-only-mfa-key-0123456789-abcdef")
                )
            );

            context.register(
                PropertySourcesPlaceholderConfigurer.class,
                TotpService.class
            );

            context.refresh();

            assertNotNull(context.getBean(TotpService.class));
        }
    }
}
