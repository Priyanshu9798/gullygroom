package com.gullygroom.operations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.gullygroom.GullyGroomApplication;
import com.gullygroom.common.web.CorrelationIdFilter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.Arrays;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.security.test.context.support.WithMockUser;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
@ActiveProfiles("test")
@SpringBootTest(classes = GullyGroomApplication.class)
@AutoConfigureMockMvc
class Phase08dBaselineTest {
    @Container @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.12-alpine");

    @Container
    static GenericContainer<?> redis = new GenericContainer<>("redis:7.4.12-alpine").withExposedPorts(6379);

    @DynamicPropertySource
    static void redisProperties(DynamicPropertyRegistry properties) {
        properties.add("spring.data.redis.host", redis::getHost);
        properties.add("spring.data.redis.port", () -> redis.getMappedPort(6379));
        properties.add("spring.data.redis.password", () -> "");
    }

    @org.junit.jupiter.api.AfterAll
    static void stopRedisClient(@Autowired org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory client) {
        client.stop();
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired MeterRegistry meters;
    @Autowired AdminInfrastructureController monitoring;

    @FunctionalInterface
    interface Request { void run() throws Exception; }

    void sample(String label, Request request) throws Exception {
        long start = System.nanoTime();
        request.run();
        long coldMicros = TimeUnit.NANOSECONDS.toMicros(System.nanoTime() - start);
        for (int i = 0; i < 5; i++) request.run();
        long[] warm = new long[30];
        for (int i = 0; i < warm.length; i++) {
            start = System.nanoTime();
            request.run();
            warm[i] = TimeUnit.NANOSECONDS.toMicros(System.nanoTime() - start);
        }
        Arrays.sort(warm);
        System.out.printf(Locale.ROOT,
            "PHASE08D_BASELINE %s coldUs=%d warmN=30 p50Us=%d p95Us=%d p99Us=%d errors=0%n",
            label, coldMicros, warm[14], warm[28], warm[29]);
    }

    @Test
    void publicReadBaselineAndHealthBoundary() throws Exception {
        String slug = "phase08d-" + UUID.randomUUID();
        long owner = db.queryForObject("""
            insert into users(email,password_hash,role,account_status,email_verified)
            values(?,'disabled','OWNER','ACTIVE',true) returning id
            """, Long.class, slug + "@example.invalid");
        long shop = db.queryForObject("""
            insert into shops(public_id,owner_user_id,name,slug,shop_type,status)
            values(gen_random_uuid(),?,'Baseline Studio',?,'GENTS','ACTIVE') returning id
            """, Long.class, owner, slug);
        db.update("""
            insert into shop_addresses(shop_id,address_line_1,locality,city,state,postal_code)
            values(?,'Road','Town','Test','Test','482001')
            """, shop);
        long heapBefore = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
        sample("homepage-list", () -> mvc.perform(get("/api/v1/shops?size=8")
            .with(request -> { request.setRemoteAddr("192.0.2.11"); return request; }))
            .andExpect(status().isOk()));
        sample("salon-search", () -> mvc.perform(get("/api/v1/shops?q=Baseline&size=8")
            .with(request -> { request.setRemoteAddr("192.0.2.12"); return request; }))
            .andExpect(status().isOk()));
        sample("salon-detail", () -> mvc.perform(get("/api/v1/shops/{slug}", slug)
            .with(request -> { request.setRemoteAddr("192.0.2.13"); return request; }))
            .andExpect(status().isOk()));
        sample("amenities", () -> mvc.perform(get("/api/v1/amenities")
            .with(request -> { request.setRemoteAddr("192.0.2.14"); return request; }))
            .andExpect(status().isOk()));
        sample("public-reviews", () -> mvc.perform(get("/api/v1/shops/{slug}/reviews", slug)
            .with(request -> { request.setRemoteAddr("192.0.2.15"); return request; }))
            .andExpect(status().isOk()));
        mvc.perform(get("/actuator/health").header(CorrelationIdFilter.HEADER_NAME, "phase08d-safe"))
            .andExpect(status().isOk())
            .andExpect(header().string(CorrelationIdFilter.HEADER_NAME, "phase08d-safe"))
            .andExpect(jsonPath("$.components").doesNotExist());
        mvc.perform(get("/actuator/health/readiness"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.components").doesNotExist());
        mvc.perform(get("/actuator/metrics"))
            .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/admin/monitoring"))
            .andExpect(status().isUnauthorized());
        long heapAfter = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
        System.out.printf(Locale.ROOT,
            "PHASE08D_CONTEXT shops=%d heapBeforeBytes=%d heapAfterBytes=%d meterCount=%d%n",
            db.queryForObject("select count(*) from shops", Integer.class), heapBefore, heapAfter,
            meters.getMeters().size());
        assertThat(meters.getMeters()).isNotEmpty();
        assertThat(meters.find("http.server.requests").meters()).isNotEmpty();
        assertThat(meters.find("hikaricp.connections.active").meters()).isNotEmpty();
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void reviewBacklogUsesReadOnlyAggregate() {
        assertThat(monitoring.status()).containsEntry("reviewRefunds", 0L)
            .containsEntry("oldestReviewRefundSeconds", 0L);
    }
}
