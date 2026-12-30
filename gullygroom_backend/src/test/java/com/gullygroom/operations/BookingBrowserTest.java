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
    static PostgreSQLContainer postgres = new PostgreSQLContainer(
        Boolean.getBoolean("rc.pg18") ? "postgres:18.7-alpine" : "postgres:17.12-alpine");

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

    @Autowired Allocation allocator;
    @Autowired VisitPayments payments;
    @Autowired VisitCheckinOtp checkinOtp;
    @Autowired CustomerReferrals referrals;
    @Autowired OfferCampaigns offers;
    @Autowired SalonReferrals salonReferrals;
    @Autowired org.springframework.transaction.support.TransactionTemplate tx;

    // Advance the test attendance clock to the slot. Use the real owner policy and lifecycle.
    UUID completeFor(String address) {
        var visit=db.queryForMap("""
            select v.id,v.starts,s.owner_user_id from gg_visits v join shops s on s.id=v.shop
            join users u on u.id=v.customer where u.email=? and v.state='CONFIRMED'
            """,address);
        var id=(UUID)visit.get("id");
        var clock=Clock.fixed(((java.sql.Timestamp)visit.get("starts")).toInstant(),ZoneOffset.UTC);
        var actions=new VisitActions(new SalonAccess(db),allocator,clock,payments,new CancellationPolicyService(db),new FinancialLedger(db),checkinOtp,referrals,offers,salonReferrals);
        var customerId=db.queryForObject("select customer from gg_visits where id=?",Long.class,id);
        db.update("update users set mobile_e164=?,mobile_verified=true where id=?","+1555"+String.format(Locale.ROOT,"%08d",customerId),customerId);
        var jwt=org.springframework.security.oauth2.jwt.Jwt.withTokenValue("fixture")
            .subject(visit.get("owner_user_id").toString()).header("alg","RS256").build();
        var context=org.springframework.security.core.context.SecurityContextHolder.getContext();
        context.setAuthentication(new org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken(jwt,List.of()));
        try {
            context.setAuthentication(new org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken(
                org.springframework.security.oauth2.jwt.Jwt.withTokenValue("fixture").subject(customerId.toString()).header("alg","RS256").build(),List.of()));
            String code=(String)checkinOtp.issue(id).get("devCode");
            context.setAuthentication(new org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken(jwt,List.of()));
            tx.executeWithoutResult(status->actions.apply(id,"checkin",new Visits.Decision("checkin",null,code),10));
            for(String action:List.of("start","finish"))
                tx.executeWithoutResult(status->actions.apply(id,action,null,10));
        } finally {
            org.springframework.security.core.context.SecurityContextHolder.clearContext();
        }

        return id;
    }

    void launch(String pwd, java.nio.file.Path mailbox) throws Exception {
        launch(pwd,mailbox,null);
    }

    void launch(String pwd, java.nio.file.Path mailbox,UUID completed) throws Exception {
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
        Process adminPreview=null;
        int adminPort=0;
        if(completed!=null) {
            try(var socket=new java.net.ServerSocket(0)){adminPort=socket.getLocalPort();}
            var adminDir=java.nio.file.Path.of("..","gullygroom_admin").toAbsolutePath().normalize().toFile();
            var adminCommand=new ProcessBuilder("npm.cmd","run","preview","--","--host","127.0.0.1","--port",Integer.toString(adminPort),"--strictPort");
            adminCommand.directory(adminDir).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD);
            adminCommand.environment().put("GG_API_PROXY_TARGET","http://127.0.0.1:"+port);
            adminPreview=adminCommand.start();
            var client=java.net.http.HttpClient.newHttpClient();
            var deadline=System.nanoTime()+java.time.Duration.ofSeconds(30).toNanos();
            while(System.nanoTime()<deadline) {
                try {var response=client.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create("http://127.0.0.1:"+adminPort+"/login")).timeout(java.time.Duration.ofSeconds(2)).GET().build(),java.net.http.HttpResponse.BodyHandlers.discarding());if(response.statusCode()<500)break;}
                catch(Exception starting){Thread.sleep(250);}
                if(!adminPreview.isAlive())throw new IllegalStateException("Dedicated admin preview exited before it became available.");
            }
        }
        var runner = new ProcessBuilder("node", "src/test/browser/booking.cjs")
            .redirectErrorStream(true)
            .redirectOutput(ProcessBuilder.Redirect.PIPE);
        runner.environment().put("TEST_PORT", "" + port);
        runner.environment().put("TEST_LOGIN", pwd);
        runner.environment().put("TEST_SIGN", gateway.secret);
        runner
            .environment()
            .put("TEST_DATE", LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(2).toString());
        if(completed!=null) runner.environment().put("TEST_COMPLETED",completed.toString());
        if(completed!=null) runner.environment().put("TEST_ADMIN_ORIGIN","http://127.0.0.1:"+adminPort);
        if (mailbox != null) runner.environment().put("TEST_MAILBOX", mailbox.toString());
        var proc = runner.start();
        try {
            assertThat(proc.waitFor("true".equals(System.getenv("GG_ROLE_SWEEP")) ? 360 : 150, TimeUnit.SECONDS)).isTrue();
            System.out.println(new String(proc.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
            assertThat(proc.exitValue()).isZero();
        } finally {
            if (proc.isAlive()) proc.destroyForcibly();
            if(adminPreview!=null&&adminPreview.isAlive())adminPreview.destroyForcibly();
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
        assertThat(db.update("insert into admin_allowlist(email) values('gg05-admin1@example.invalid') on conflict do nothing")).isOne();
        launch(pwd, null);
        assertThat(
            db.queryForObject("select count(*) from gg_visits where state='CONFIRMED'", Integer.class)
        ).isEqualTo(2);
        assertThat(
            db.queryForObject("select count(*) from booking_inbox where event='CONFIRMED'", Integer.class)
        ).isEqualTo(6);
        verifyNoInteractions(email);
        var id=completeFor("gg05-customer1@example.invalid");
        launch(pwd,null,id);
        assertThat(db.queryForObject("select count(*) from visit_reviews where visit=?",Integer.class,id)).isEqualTo(2);
        verifyNoInteractions(email);
    }
}
