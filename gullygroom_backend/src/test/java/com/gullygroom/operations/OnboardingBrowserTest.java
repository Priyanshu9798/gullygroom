package com.gullygroom.operations;

import static org.mockito.Mockito.*;

import com.gullygroom.notification.DeliveryResult;
import com.gullygroom.notification.EmailMessage;
import java.nio.file.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named = "GG_BROWSER", matches = "true")
class OnboardingBrowserTest extends BrowserFixture {

    private static final String PASSWORD = "Aa1!" + UUID.randomUUID();

    @DynamicPropertySource
    static void bootstrap(DynamicPropertyRegistry registry) {
        registry.add("app.auth.admin-bootstrap.enabled", () -> true);
        registry.add("app.auth.admin-bootstrap.email", () -> "admin@example.invalid");
        registry.add("app.auth.admin-bootstrap.password", () -> PASSWORD);
    }

    @Test
    void registrationToConfirmation(@TempDir Path mailbox) throws Exception {
        when(email.send(any())).thenAnswer(call -> {
            EmailMessage message = call.getArgument(0);
            var file = mailbox.resolve(message.to()).normalize();
            if (!mailbox.equals(file.getParent())) throw new IllegalArgumentException();
            Files.writeString(file, message.textBody());
            return new DeliveryResult(true, "fixture", "local");
        });
        launch(PASSWORD, mailbox);
        org.assertj.core.api.Assertions.assertThat(db.queryForList(
            "select distinct cast(start_time as text)||'-'||cast(end_time as text) from shop_business_intervals",
            String.class)).containsExactly("09:00:00-18:00:00");
    }
}
