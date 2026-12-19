package com.gullygroom.operations;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.gullygroom.notification.EmailSender;
import java.time.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.*;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
@org.springframework.test.annotation.DirtiesContext(classMode = org.springframework.test.annotation.DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = { "logging.level.org.springframework.web=INFO", "server.address=127.0.0.1", "app.rate-limit.enabled=true" }
)
@ActiveProfiles("test")
abstract class BrowserFixture {

    // Stop the client before Testcontainers removes Redis and triggers reconnects.
    @org.junit.jupiter.api.AfterAll
    static void stopRedisClient(@Autowired org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory client) {
        client.stop();
    }

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.12-alpine");

    @Container
    static GenericContainer<?> redis = new GenericContainer<>("redis:7.4.12-alpine").withExposedPorts(6379);

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registry.add("spring.data.redis.host", redis::getHost);
        registry.add("spring.data.redis.port", () -> redis.getMappedPort(6379));
        registry.add("spring.data.redis.password", () -> "");
    }

    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate db;

    @Autowired
    PasswordEncoder encoder;

    @MockitoBean
    RazorpayGateway gateway;

    @MockitoBean
    EmailSender email;

    void launch(String pwd, java.nio.file.Path mailbox) throws Exception {
        gateway.key = "rzp_test_fixture";
        gateway.secret = UUID.randomUUID().toString();
        doAnswer(call ->
            Map.of(
                "id",
                "order_" + call.getArgument(0).toString().replace("-", ""),
                "currency",
                "INR",
                "amount",
                500
            )
        )
            .when(gateway)
            .create(any(), anyInt());
        doAnswer(call ->
            Map.of(
                "id",
                call.getArgument(0).toString(),
                "order_id",
                call.getArgument(0).toString().replace("pay_", "order_"),
                "currency",
                "INR",
                "status",
                "captured",
                "amount",
                500,
                "amount_refunded",
                0
            )
        )
            .when(gateway)
            .fetch(anyString());
        var runner = new ProcessBuilder("node", "src/test/browser/booking.cjs")
            .redirectErrorStream(true)
            .redirectOutput(ProcessBuilder.Redirect.PIPE);
        runner.environment().put("TEST_PORT", "" + port);
        runner.environment().put("TEST_LOGIN", pwd);
        runner.environment().put("TEST_SIGN", gateway.secret);
        runner
            .environment()
            .put("TEST_DATE", LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(2).toString());
        if (mailbox != null) runner.environment().put("TEST_MAILBOX", mailbox.toString());
        var proc = runner.start();
        try {
            assertThat(proc.waitFor(150, TimeUnit.SECONDS)).isTrue();
            System.out.println(new String(proc.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
            assertThat(proc.exitValue()).isZero();
        } finally {
            if (proc.isAlive()) proc.destroyForcibly();
        }
    }
}

@EnabledIfEnvironmentVariable(named = "GG_BROWSER", matches = "true")
class BookingBrowserTest extends BrowserFixture {

    @Test
    void browser() throws Exception {
        String pwd = "Aa1!" + UUID.randomUUID();
        var seed = new BookingDemo(db, encoder);
        seed.password = pwd;
        seed.seed();
        launch(pwd, null);
        assertThat(
            db.queryForObject("select count(*) from gg_visits where state='CONFIRMED'", Integer.class)
        ).isEqualTo(2);
        assertThat(
            db.queryForObject("select count(*) from booking_inbox where event='CONFIRMED'", Integer.class)
        ).isEqualTo(6);
        verifyNoInteractions(email);
    }
}
