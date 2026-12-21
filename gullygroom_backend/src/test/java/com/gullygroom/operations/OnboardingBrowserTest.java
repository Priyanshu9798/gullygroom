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

    @org.springframework.test.context.bean.override.mockito.MockitoBean
    MediaProvider media;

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
        System.out.println("JVM zone " + java.time.ZoneId.systemDefault());
        when(media.name()).thenReturn("mock");
        when(media.enabled()).thenReturn(true);
        when(media.deliveryEnabled()).thenReturn(true);
        when(media.cleanupEnabled()).thenReturn(true);
        when(media.upload(any(),any())).thenAnswer(call->new MediaProvider.Verified(
            call.getArgument(0),"png",1,1,68,1));
        when(media.delivery(any(),anyLong(),any(),org.mockito.ArgumentMatchers.anyInt(),org.mockito.ArgumentMatchers.anyInt()))
            .thenReturn(new MediaLibrary.Delivery(1,320,480,java.util.Map.of(320,"https://uploads.invalid/view"),"https://uploads.invalid/view"));
        when(media.avatar(any(),anyLong())).thenReturn(java.util.Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII="));
        launch(PASSWORD, mailbox);
        if (System.getenv("GG_ACCEPT_IMAGE") != null) {
            // Only the disposable instance built by this test can be attached.
            var runner = new ProcessBuilder("node", "src/test/browser/image-acceptance.cjs")
                .redirectErrorStream(true);
            var env = runner.environment();
            env.put("FIXTURE_PG", postgres.getContainerId());
            env.put("FIXTURE_LOGIN", PASSWORD);
            env.put("DB_USERNAME", postgres.getUsername());
            env.put("DB_PASSWORD", postgres.getPassword());
            env.put("DB_URL", "jdbc:postgresql://fixture-pg:5432/" + postgres.getDatabaseName());
            var proc = runner.start();
            try {
                org.assertj.core.api.Assertions.assertThat(
                    proc.waitFor(210, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
                System.out.println(new String(proc.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
                org.assertj.core.api.Assertions.assertThat(proc.exitValue()).isZero();
            } finally {
                if (proc.isAlive()) proc.destroyForcibly();
            }
        }
        org.assertj.core.api.Assertions.assertThat(db.queryForObject(
            """
            select count(*) from gg_visits where state='CONFIRMED'
            and (starts at time zone 'UTC')::time=time '03:30'
            and (finishes at time zone 'Asia/Kolkata')::time=time '09:30'
            and (released at time zone 'Asia/Kolkata')::time=time '09:35'
            """, Integer.class)).isOne();
        org.assertj.core.api.Assertions.assertThat(db.queryForList(
            "select distinct cast(start_time as text)||'-'||cast(end_time as text) from shop_business_intervals",
            String.class)).containsExactly("09:00:00-18:00:00");
        var completed=completeFor("customer@example.invalid");
        launch(PASSWORD,mailbox,completed);
        org.assertj.core.api.Assertions.assertThat(db.queryForObject(
            "select count(*) from visit_reviews where visit=? and visibility='PUBLISHED'",Integer.class,completed)).isEqualTo(2);
        org.assertj.core.api.Assertions.assertThat(db.queryForObject(
            "select count(*) from retention_jobs where visit=?",Integer.class,completed)).isZero();
    }
}
