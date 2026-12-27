package com.gullygroom.auth;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gullygroom.common.exception.BusinessRuleException;
import com.gullygroom.common.exception.ServiceUnavailableException;
import com.gullygroom.config.RateLimitProperties;
import com.gullygroom.security.PasswordPolicyService;
import com.gullygroom.security.RedisRateLimiter;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.proc.SecurityContext;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.Callable;
import static org.junit.jupiter.api.Assertions.assertEquals;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@org.springframework.test.annotation.DirtiesContext(classMode = org.springframework.test.annotation.DirtiesContext.ClassMode.AFTER_CLASS)
@ActiveProfiles("test")
@Import(CapturingNotificationTestConfig.class)
@TestPropertySource(properties = {
        "app.rate-limit.rules.login.max-requests=3",
        "app.rate-limit.rules.login.window-seconds=60",
        "app.rate-limit.rules.public-catalog.max-requests=2",
        "app.rate-limit.rules.public-catalog.window-seconds=60"
})
class JwtAndRateLimitIntegrationTest {

    // Stop the client before Testcontainers removes Redis and triggers reconnects.
    @org.junit.jupiter.api.AfterAll
    static void stopRedisClient(@Autowired org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory client) {
        client.stop();
    }

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.12-alpine");

    @Container
    static GenericContainer<?> redis = new GenericContainer<>("redis:7.4.12-alpine")
            .withExposedPorts(6379);

    @DynamicPropertySource
    static void redisProps(DynamicPropertyRegistry registry) {
        registry.add("spring.data.redis.host", redis::getHost);
        registry.add("spring.data.redis.port", () -> redis.getMappedPort(6379));
        registry.add("spring.data.redis.password", () -> "");
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private RedisRateLimiter liveRateLimiter;

    @Test
    void concurrentCatalogChecksAdmitOnlyQuota() throws Exception {
        String key = "concurrent-" + UUID.randomUUID();
        var tasks = new java.util.ArrayList<Callable<Boolean>>();
        for (int i = 0; i < 8; i++) {
            tasks.add(() -> {
                try {
                    liveRateLimiter.checkLimit("public-catalog", key);
                    return true;
                } catch (com.gullygroom.common.exception.RateLimitExceededException ex) {
                    return false;
                }
            });
        }
        var executor = Executors.newFixedThreadPool(8);
        try {
            long admitted = 0;
            for (var result : executor.invokeAll(tasks)) if (result.get()) admitted++;
            assertEquals(2, admitted);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void redisDisconnectionFailsClosedAndRecovers() {
        String key = "redis-pause-" + UUID.randomUUID();
        var docker = DockerClientFactory.instance().client();
        docker.pauseContainerCmd(redis.getContainerId()).exec();
        try {
            org.junit.jupiter.api.Assertions.assertThrows(ServiceUnavailableException.class,
                    () -> liveRateLimiter.checkLimit("public-catalog", key));
        } finally {
            docker.unpauseContainerCmd(redis.getContainerId()).exec();
        }
        org.junit.jupiter.api.Assertions.assertDoesNotThrow(
                () -> liveRateLimiter.checkLimit("public-catalog", key));
    }

    @Test
    void publicCatalogRejectsSpoofedForwardingAndReturnsRetryAfter() throws Exception {
        for (int i = 0; i < 2; i++) {
            int attempt = i;
            mockMvc.perform(get("/api/v1/shops").with(request -> {
                request.setRemoteAddr("198.51.100.77");
                request.addHeader("X-Forwarded-For", "203.0.113." + (attempt + 1));
                return request;
            })).andExpect(status().isOk());
        }
        mockMvc.perform(get("/api/v1/shops").with(request -> {
            request.setRemoteAddr("198.51.100.77");
            request.addHeader("X-Forwarded-For", "203.0.113.200");
            return request;
        })).andExpect(status().isTooManyRequests())
                .andExpect(header().string(HttpHeaders.RETRY_AFTER,
                        org.hamcrest.Matchers.matchesPattern("[1-9][0-9]*")));
    }

    @Test
    void oversizedJsonIsRejectedBeforeAuthenticationWork() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(new byte[1048577]))
                .andExpect(status().isPayloadTooLarge());
    }

    @Autowired
    private JwtEncoder jwtEncoder;

    @Autowired
    private PasswordPolicyService passwordPolicyService;

    @Autowired
    private CapturingNotificationTestConfig.CapturingEmailSender emailSender;

    @Test
    void rejectsExpiredWrongIssuerWrongAudienceAndInvalidSignatureJwts() throws Exception {
        Instant now = Instant.now();

        // 1. Expired JWT
        String expired = jwtEncoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(SignatureAlgorithm.RS256).build(),
                JwtClaimsSet.builder()
                        .issuer("https://api.gullygroom.in")
                        .audience(List.of("gullygroom-web"))
                        .subject("1")
                        .issuedAt(now.minusSeconds(3600))
                        .expiresAt(now.minusSeconds(60))
                        .id(UUID.randomUUID().toString())
                        .claim("role", "CUSTOMER")
                        .build())).getTokenValue();

        mockMvc.perform(get("/api/v1/users/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + expired))
                .andExpect(status().isUnauthorized());

        // 2. Wrong issuer
        String wrongIssuer = jwtEncoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(SignatureAlgorithm.RS256).build(),
                JwtClaimsSet.builder()
                        .issuer("https://evil.example.com")
                        .audience(List.of("gullygroom-web"))
                        .subject("1")
                        .issuedAt(now)
                        .expiresAt(now.plusSeconds(300))
                        .build())).getTokenValue();

        mockMvc.perform(get("/api/v1/users/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + wrongIssuer))
                .andExpect(status().isUnauthorized());

        // 3. Wrong audience
        String wrongAudience = jwtEncoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(SignatureAlgorithm.RS256).build(),
                JwtClaimsSet.builder()
                        .issuer("https://api.gullygroom.in")
                        .audience(List.of("other-service"))
                        .subject("1")
                        .issuedAt(now)
                        .expiresAt(now.plusSeconds(300))
                        .build())).getTokenValue();

        mockMvc.perform(get("/api/v1/users/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + wrongAudience))
                .andExpect(status().isUnauthorized());

        // 4. Invalid signature (different RSA keypair)
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        kpg.initialize(2048);
        KeyPair foreign = kpg.generateKeyPair();
        NimbusJwtEncoder foreignEncoder = new NimbusJwtEncoder(new ImmutableJWKSet<SecurityContext>(
                new JWKSet(new RSAKey.Builder((RSAPublicKey) foreign.getPublic())
                        .privateKey((RSAPrivateKey) foreign.getPrivate()).build())));
        String forged = foreignEncoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(SignatureAlgorithm.RS256).build(),
                JwtClaimsSet.builder()
                        .issuer("https://api.gullygroom.in")
                        .audience(List.of("gullygroom-web"))
                        .subject("1")
                        .issuedAt(now)
                        .expiresAt(now.plusSeconds(300))
                        .build())).getTokenValue();

        mockMvc.perform(get("/api/v1/users/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + forged))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void redisRateLimiterReturns429WithRetryAfterAndFailsClosedWhenRedisDown() throws Exception {
        String payload = """
                {"identifier": "ratelimit@gullygroom.in", "password": "WrongPassword123!"}
                """;

        for (int i = 0; i < 3; i++) {
            mockMvc.perform(post("/api/v1/auth/login")
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(payload))
                    .andExpect(status().isUnauthorized());
        }

        // 4th attempt exceeds limit -> 429 Too Many Requests + Retry-After
        mockMvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                .andExpect(jsonPath("$.code").value("RATE_LIMIT_EXCEEDED"));

        // Redis unavailability fails closed with ServiceUnavailableException (503)
        StringRedisTemplate downRedis = Mockito.mock(StringRedisTemplate.class);
        Mockito.when(downRedis.execute(Mockito.any(), Mockito.anyList(), Mockito.any()))
                .thenThrow(new DataAccessResourceFailureException("Redis connection refused"));
        RedisRateLimiter failClosedLimiter = new RedisRateLimiter(
                downRedis,
                new RateLimitProperties(true, Map.of("login", new RateLimitProperties.LimitRule(10, 60))));

        assertThatThrownBy(() -> failClosedLimiter.checkLimit("login", "127.0.0.1"))
                .isInstanceOf(ServiceUnavailableException.class);
    }

    @Test
    void emailProviderFailureReturns503AndBcryptRejectsOver72Bytes() throws Exception {
        emailSender.failNextSend();
        mockMvc.perform(post("/api/v1/auth/register")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "Provider Outage",
                                  "email": "outage@gullygroom.in",
                                  "password": "StrongPassword123!",
                                  "role": "CUSTOMER",
                                  "termsAccepted": true
                                }
                                """))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"));

        String over72Bytes = "a".repeat(73);
        assertThatThrownBy(() -> passwordPolicyService.hashPassword(over72Bytes))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("72 UTF-8 bytes");
    }
}
