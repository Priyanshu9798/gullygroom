package com.gullygroom.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.gullygroom.security.TokenCryptoService;
import com.gullygroom.user.AccountStatus;
import com.gullygroom.user.UserAccount;
import com.gullygroom.user.UserAccountRepository;
import com.gullygroom.user.UserRole;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.nio.ByteBuffer;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.GenericContainer;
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
        "app.rate-limit.rules.login.max-requests=50",
        "app.rate-limit.rules.register.max-requests=50",
        "app.rate-limit.rules.email-otp-verify.max-requests=50",
        "app.rate-limit.rules.email-otp-send.max-requests=50",
        "app.auth.otp.resend-cooldown-seconds=1"
})
@org.junit.jupiter.api.extension.ExtendWith(org.springframework.boot.test.system.OutputCaptureExtension.class)
class AuthIntegrationTest {
    @org.junit.jupiter.api.Test
    void secretCanary(org.springframework.boot.test.system.CapturedOutput output) throws Exception {
        String secret = "canary-" + java.util.UUID.randomUUID();
        mockMvc.perform(post("/api/v1/auth/login").with(csrf())
                .contentType("application/json")
                .content("{\"identifier\":\"none@example.org\",\"password\":\"" + secret + "\"}"))
                .andExpect(status().isUnauthorized());
        for (Object dto : java.util.List.of(
                new AuthDtos.TokenResponse(secret, "Bearer", 10),
                new AuthDtos.ResetPasswordRequest(secret, secret),
                new AuthDtos.AcceptStaffInvitationRequest(secret, secret, secret),
                new AuthDtos.VerifyEmailRequest(secret, secret),
                new RefreshSessionService.IssuedTokens(secret, 10, secret, null))) {
            org.junit.jupiter.api.Assertions.assertFalse(dto.toString().contains(secret));
        }
        org.junit.jupiter.api.Assertions.assertFalse(output.getAll().contains(secret));
    }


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
    private CapturingNotificationTestConfig.CapturingEmailSender emailSender;

    @Autowired
    private CapturingNotificationTestConfig.CapturingSmsSender smsSender;

    @Autowired
    private UserAccountRepository userAccountRepository;

    @Autowired
    private DevelopmentAdminProvisioningService developmentAdminProvisioningService;

    @Autowired
    private VerificationChallengeRepository challengeRepository;

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Test
    void ownerCannotReadOrChangeAnotherSalonsStaffOverHttp() throws Exception {
        String suffix = UUID.randomUUID().toString();
        Instant now = Instant.now();
        UserAccount ownerA = userAccountRepository.save(new UserAccount("owner-a-" + suffix + "@example.invalid", null,
                "unused-test-password-hash", UserRole.OWNER, AccountStatus.ACTIVE, true, now, now, now));
        UserAccount ownerB = userAccountRepository.save(new UserAccount("owner-b-" + suffix + "@example.invalid", null,
                "unused-test-password-hash", UserRole.OWNER, AccountStatus.ACTIVE, true, now, now, now));
        long shopA = jdbc.queryForObject("insert into shops(public_id,owner_user_id,name,slug,shop_type,status) values(gen_random_uuid(),?,'A',?,'GENTS','ACTIVE') returning id",
                Long.class, ownerA.getId(), "owner-a-" + suffix);
        long shopB = jdbc.queryForObject("insert into shops(public_id,owner_user_id,name,slug,shop_type,status) values(gen_random_uuid(),?,'B',?,'GENTS','ACTIVE') returning id",
                Long.class, ownerB.getId(), "owner-b-" + suffix);
        long staffB = jdbc.queryForObject("insert into shop_staff(shop_id,user_id,display_name,level,status) values(?,?,'Owner B','SENIOR','ACTIVE') returning id",
                Long.class, shopB, ownerB.getId());
        var request = new org.springframework.mock.web.MockHttpServletRequest();
        request.setRemoteAddr("127.0.0.1");
        String bearerA = "Bearer " + adminSessionService.createInitialSession(ownerA, request).accessToken();
        String bearerB = "Bearer " + adminSessionService.createInitialSession(ownerB, request).accessToken();

        mockMvc.perform(get("/api/v1/owner/shops/" + shopA + "/staff").header(HttpHeaders.AUTHORIZATION, bearerA))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/owner/shops/" + shopB + "/staff/" + staffB)
                        .header(HttpHeaders.AUTHORIZATION, bearerA))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/v1/owner/shops/" + shopB + "/staff/" + staffB + "/status")
                        .header(HttpHeaders.AUTHORIZATION, bearerA).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"INACTIVE\",\"version\":0}"))
                .andExpect(status().isForbidden());
        assertThat(jdbc.queryForObject("select status from shop_staff where id=?", String.class, staffB)).isEqualTo("ACTIVE");
        mockMvc.perform(get("/api/v1/owner/shops/" + shopB + "/staff/" + staffB)
                        .header(HttpHeaders.AUTHORIZATION, bearerB))
                .andExpect(status().isOk());
    }

    @Test
    void customerCannotReadOrDeleteAnotherCustomersFavourite() throws Exception {
        String suffix = UUID.randomUUID().toString();
        Instant now = Instant.now();
        UserAccount owner = userAccountRepository.save(new UserAccount("fav-owner-" + suffix + "@example.invalid", null,
                "unused-test-password-hash", UserRole.OWNER, AccountStatus.ACTIVE, true, now, now, now));
        String slug = "fav-" + suffix;
        jdbc.update("insert into shops(public_id,owner_user_id,name,slug,shop_type,status) values(gen_random_uuid(),?,'Studio',?,'GENTS','ACTIVE')",
                owner.getId(), slug);
        UserAccount first = userAccountRepository.save(new UserAccount("fav-a-" + suffix + "@example.invalid", null,
                "unused-test-password-hash", UserRole.CUSTOMER, AccountStatus.ACTIVE, true, now, now, now));
        UserAccount second = userAccountRepository.save(new UserAccount("fav-b-" + suffix + "@example.invalid", null,
                "unused-test-password-hash", UserRole.CUSTOMER, AccountStatus.ACTIVE, true, now, now, now));
        var request = new org.springframework.mock.web.MockHttpServletRequest();
        request.setRemoteAddr("127.0.0.1");
        String firstBearer = "Bearer " + adminSessionService.createInitialSession(first, request).accessToken();
        String secondBearer = "Bearer " + adminSessionService.createInitialSession(second, request).accessToken();

        mockMvc.perform(put("/api/v1/favourites/" + slug).header(HttpHeaders.AUTHORIZATION, firstBearer).with(csrf()))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/favourites").header(HttpHeaders.AUTHORIZATION, secondBearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
        mockMvc.perform(delete("/api/v1/favourites/" + slug).header(HttpHeaders.AUTHORIZATION, secondBearer).with(csrf()))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/favourites").header(HttpHeaders.AUTHORIZATION, firstBearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1));
    }

    @Test
    void logoutAllInvalidatesCustomerAccessTokenImmediately() throws Exception {
        String email = "session-revocation-" + UUID.randomUUID() + "@example.invalid";
        Instant now = Instant.now();
        UserAccount customer = userAccountRepository.save(new UserAccount(email, null,
                "unused-test-password-hash", UserRole.CUSTOMER, AccountStatus.ACTIVE, true,
                now, now, now));
        var request = new org.springframework.mock.web.MockHttpServletRequest();
        request.setRemoteAddr("127.0.0.1");
        var tokens = adminSessionService.createInitialSession(customer, request);
        String bearer = "Bearer " + tokens.accessToken();

        mockMvc.perform(get("/api/v1/users/me/sessions")
                        .header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/auth/logout-all")
                        .header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/users/me/sessions")
                        .header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void repairedAdministratorAuthenticatesThroughMfaAndReadsProfile() throws Exception {
        String email = "repaired-admin-" + UUID.randomUUID() + "@example.invalid";
        Instant now = Instant.now();
        UserAccount admin = userAccountRepository.save(new UserAccount(email, null, "unused-test-password-hash",
                UserRole.ADMIN, AccountStatus.ACTIVE, true, now, now, now));
        var entry = new com.gullygroom.auth.mfa.AdminAllowlistEntry(); entry.setEmail(email); entry.setActive(true);
        adminAllowlist.save(entry);
        developmentAdminProvisioningService.repairProfile(email);

        var request = new org.springframework.mock.web.MockHttpServletRequest(); request.setRemoteAddr("127.0.0.1");
        var pending = adminSessionService.createInitialSession(admin, request);
        MvcResult refreshed = mockMvc.perform(post("/api/v1/auth/refresh").with(csrf())
                .cookie(new Cookie("gg_refresh_token", pending.rawRefreshToken())))
                .andExpect(status().isOk()).andReturn();
        String pendingJwt = objectMapper.readTree(refreshed.getResponse().getContentAsString()).get("accessToken").asText();
        MvcResult setup = mockMvc.perform(post("/api/v1/admin/mfa/enroll")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + pendingJwt))
                .andExpect(status().isOk()).andReturn();
        String secret = objectMapper.readTree(setup.getResponse().getContentAsString()).get("secret").asText();
        String code = totp(secret, System.currentTimeMillis() / 1000 / 30);
        MvcResult confirmed = mockMvc.perform(post("/api/v1/admin/mfa/enroll/confirm").with(csrf())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + pendingJwt)
                .contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"" + code + "\"}"))
                .andExpect(status().isOk()).andReturn();
        String token = objectMapper.readTree(confirmed.getResponse().getContentAsString()).get("token").get("accessToken").asText();
        mockMvc.perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.role").value("ADMIN"))
                .andExpect(jsonPath("$.fullName").value("GullyGroom Phase 07 Synthetic Administrator"));
    }

    private static String totp(String secret, long step) throws Exception {
        String normalized = secret.replace("=", "").toUpperCase();
        byte[] key = new byte[normalized.length() * 5 / 8];
        long buffer = 0L; int bits = 0, index = 0;
        String alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
        for (char c : normalized.toCharArray()) {
            buffer = (buffer << 5) | alphabet.indexOf(c);
            bits += 5;
            if (bits >= 8) {
                bits -= 8;
                key[index++] = (byte) ((buffer >> bits) & 255L);
                buffer &= bits == 0 ? 0L : (1L << bits) - 1L;
            }
        }
        byte[] hash; try{Mac mac=Mac.getInstance("HmacSHA1");mac.init(new SecretKeySpec(key,"HmacSHA1"));hash=mac.doFinal(ByteBuffer.allocate(8).putLong(step).array());}catch(Exception e){throw e;}
        int off=hash[hash.length-1]&15; int value=((hash[off]&127)<<24)|((hash[off+1]&255)<<16)|((hash[off+2]&255)<<8)|(hash[off+3]&255); return String.format("%06d",value%1000000);
    }

    @Autowired
    private StaffInvitationRepository staffInvitationRepository;

    @Autowired
    private TokenCryptoService tokenCryptoService;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void csrfBootstrapTokenAndHeaderWorkForRegistration() throws Exception {
        MvcResult csrfResult = mockMvc.perform(get("/api/v1/auth/csrf"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode csrfResponse = objectMapper.readTree(csrfResult.getResponse().getContentAsString());
        String csrfToken = csrfResponse.get("token").asText();
        String csrfHeaderName = csrfResponse.get("headerName").asText();
        Cookie csrfCookie = csrfResult.getResponse().getCookie("XSRF-TOKEN");
        MockHttpSession csrfSession = (MockHttpSession) csrfResult.getRequest().getSession(false);

        assertThat(csrfToken).isNotBlank();
        assertThat(csrfHeaderName).isNotBlank();

        MockHttpServletRequestBuilder registration = post("/api/v1/auth/register")
                        .header(csrfHeaderName, csrfToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "CSRF Registration",
                                  "email": "csrf.registration@gullygroom.in",
                                  "password": "StrongPassword123!",
                                  "role": "CUSTOMER",
                                  "termsAccepted": true
                                }
                                """);
        if (csrfCookie != null) {
            registration.cookie(csrfCookie);
        }
        if (csrfSession != null) {
            registration.session(csrfSession);
        }

        mockMvc.perform(registration)
                .andExpect(status().isCreated());
    }

    @Test
    void customerRegistrationVerificationLoginRefreshReplayAndLogoutFlow() throws Exception {
        String email = "customer.flow@gullygroom.in";
        String password = "StrongPassword123!";

        // 1. Register CUSTOMER -> 201 PENDING_VERIFICATION
        mockMvc.perform(post("/api/v1/auth/register")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "Aarav Sharma",
                                  "email": "%s",
                                  "password": "%s",
                                  "role": "CUSTOMER",
                                  "termsAccepted": true
                                }
                                """.formatted(email, password)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.accountStatus").value("PENDING_VERIFICATION"))
                .andExpect(jsonPath("$.emailVerified").value(false));

        UserAccount saved = userAccountRepository.findByEmail(email).orElseThrow();
        assertThat(saved.getPasswordHash()).startsWith("$2");

        // 2. Unverified login rejected (401)
        mockMvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"identifier": "%s", "password": "%s"}
                                """.formatted(email, password)))
                .andExpect(status().isUnauthorized());

        // 3. Invalid OTP rejected, then valid OTP activates account
        mockMvc.perform(post("/api/v1/auth/verify-email")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "%s", "otp": "000000"}
                                """.formatted(email)))
                .andExpect(status().isUnprocessableContent());

        String otp = emailSender.lastOtp(email);
        assertThat(otp).matches("\\d{6}");

        mockMvc.perform(post("/api/v1/auth/verify-email")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "%s", "otp": "%s"}
                                """.formatted(email, otp)))
                .andExpect(status().isOk());

        // 4. Login succeeds, returns Bearer JWT + HttpOnly refresh cookie
        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"identifier": "%s", "password": "%s"}
                                """.formatted(email, password)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(cookie().httpOnly("gg_refresh_token", true))
                .andReturn();

        String accessToken = objectMapper.readTree(loginResult.getResponse().getContentAsString())
                .get("accessToken").asText();
        Cookie refreshCookie1 = loginResult.getResponse().getCookie("gg_refresh_token");
        assertThat(refreshCookie1).isNotNull();

        mockMvc.perform(get("/api/v1/users/me/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].current").value(true));
        mockMvc.perform(get("/api/v1/users/lookup?prefix=example")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
                .andExpect(status().isForbidden());
        // 5. Authenticated /users/me succeeds
        mockMvc.perform(get("/api/v1/users/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.role").value("CUSTOMER"));

        // 6. Refresh token rotation issues new cookie
        MvcResult refreshResult = mockMvc.perform(post("/api/v1/auth/refresh")
                        .with(csrf())
                        .cookie(refreshCookie1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andReturn();

        Cookie refreshCookie2 = refreshResult.getResponse().getCookie("gg_refresh_token");
        assertThat(refreshCookie2).isNotNull();
        assertThat(refreshCookie2.getValue()).isNotEqualTo(refreshCookie1.getValue());

        // 7. Replay of old refreshCookie1 revokes entire family; refreshCookie2 now fails
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .with(csrf())
                        .cookie(refreshCookie1))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .with(csrf())
                        .cookie(refreshCookie2))
                .andExpect(status().isUnauthorized());

        // 8. Logout clears cookie
        mockMvc.perform(post("/api/v1/auth/logout")
                        .with(csrf())
                        .cookie(refreshCookie2))
                .andExpect(status().isNoContent())
                .andExpect(cookie().maxAge("gg_refresh_token", 0));
    }

    @Test
    void rejectsAdminAllowsStaffRegistrationAndEnforcesCsrf() throws Exception {
        // Missing CSRF on POST /register -> 403 Forbidden
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "No Csrf",
                                  "email": "nocsrf@gullygroom.in",
                                  "password": "StrongPassword123!",
                                  "role": "CUSTOMER",
                                  "termsAccepted": true
                                }
                                """))
                .andExpect(status().isForbidden());

        // Public ADMIN registration -> 403 Forbidden
        mockMvc.perform(post("/api/v1/auth/register")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "Fake Admin",
                                  "email": "fakeadmin@gullygroom.in",
                                  "password": "StrongPassword123!",
                                  "role": "ADMIN",
                                  "termsAccepted": true
                                }
                                """))
                .andExpect(status().isForbidden());

        // Public STAFF registration -> 403 Forbidden
        mockMvc.perform(post("/api/v1/auth/register")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {
                          "fullName": "Test Staff",
                          "email": "fakestaff@gullygroom.in",
                          "password": "StrongPassword123!",
                          "role": "STAFF",
                          "termsAccepted": true
                        }
                        """))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.role").value("STAFF"))
        .andExpect(jsonPath("$.accountStatus")
                .value("PENDING_VERIFICATION"))
        .andExpect(jsonPath("$.emailVerified").value(false));
    }

    @Test
    void ownerRegistrationDuplicateAndConcurrentRegistrationHandledSafely() throws Exception {
        String email = "owner.concurrent@gullygroom.in";
        String body = """
                {
                  "fullName": "Rohan Verma",
                  "email": "%s",
                  "password": "StrongPassword123!",
                  "role": "OWNER",
                  "termsAccepted": true
                }
                """.formatted(email);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();

        for (int i = 0; i < 2; i++) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                return mockMvc.perform(post("/api/v1/auth/register")
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                        .andReturn().getResponse().getStatus();
            }));
        }

        ready.await();
        start.countDown();

        List<Integer> statuses = new ArrayList<>();
        for (Future<Integer> f : futures) {
            statuses.add(f.get());
        }
        pool.shutdown();

        assertThat(statuses).containsExactlyInAnyOrder(201, 409);
    }

    @Test
    void mobileVerificationAndLoginAndPasswordResetAndSuspensionFlow() throws Exception {
        String email = "mobile.reset@gullygroom.in";
        String password = "StrongPassword123!";
        String mobile = "9826011223";

        // Register & verify email
        mockMvc.perform(post("/api/v1/auth/register")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "Priya Mehta",
                                  "email": "%s",
                                  "password": "%s",
                                  "mobile": "%s",
                                  "role": "CUSTOMER",
                                  "termsAccepted": true
                                }
                                """.formatted(email, password, mobile)))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/auth/verify-email")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "%s", "otp": "%s"}
                                """.formatted(email, emailSender.lastOtp(email))))
                .andExpect(status().isOk());

        // Unverified mobile cannot be used to log in
        mockMvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"identifier": "%s", "password": "%s"}
                                """.formatted(mobile, password)))
                .andExpect(status().isUnauthorized());

        // Login via email
        MvcResult loginRes = mockMvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"identifier": "%s", "password": "%s"}
                                """.formatted(email, password)))
                .andExpect(status().isOk())
                .andReturn();

        String jwt = objectMapper.readTree(loginRes.getResponse().getContentAsString())
                .get("accessToken").asText();
        Cookie refreshCookie = loginRes.getResponse().getCookie("gg_refresh_token");

        // Send & verify mobile OTP
        mockMvc.perform(post("/api/v1/auth/mobile/send-otp")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"mobile": "%s"}
                                """.formatted(mobile)))
                .andExpect(status().isOk());

        String smsOtp = smsSender.lastOtp("+919826011223");
        mockMvc.perform(post("/api/v1/auth/mobile/verify-otp")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"mobile": "%s", "otp": "%s"}
                                """.formatted(mobile, smsOtp)))
                .andExpect(status().isOk());

        // Login via verified mobile now succeeds
        mockMvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"identifier": "%s", "password": "%s"}
                                """.formatted(mobile, password)))
                .andExpect(status().isOk());

        // Changing an already-verified mobile number requires the real current password.
        mockMvc.perform(post("/api/v1/auth/mobile/send-otp")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"mobile": "9826011224"}
                                """.formatted()))
                .andExpect(status().isUnprocessableContent());

        mockMvc.perform(post("/api/v1/auth/mobile/send-otp")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"mobile": "9826011224", "currentPassword": "%s"}
                                """.formatted(password)))
                .andExpect(status().isOk());

        // Forgot password & reset password revokes existing sessions
        mockMvc.perform(post("/api/v1/auth/forgot-password")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "%s"}
                                """.formatted(email)))
                .andExpect(status().isOk());

        String resetToken = emailSender.lastResetToken(email);
        assertThat(resetToken).isNotBlank();

        String newPassword = "NewStrongPassword456!";
        mockMvc.perform(post("/api/v1/auth/reset-password")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"token": "%s", "newPassword": "%s"}
                                """.formatted(resetToken, newPassword)))
                .andExpect(status().isOk());

        // Reusing same reset token fails
        mockMvc.perform(post("/api/v1/auth/reset-password")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"token": "%s", "newPassword": "%s"}
                                """.formatted(resetToken, newPassword)))
                .andExpect(status().isUnprocessableContent());

        // Old refresh cookie and old JWT are both rejected after password reset
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .with(csrf())
                        .cookie(refreshCookie))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/users/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(status().isUnauthorized());

        // Login with new password, then suspend account -> active JWT immediately rejected
        MvcResult newLogin = mockMvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"identifier": "%s", "password": "%s"}
                                """.formatted(email, newPassword)))
                .andExpect(status().isOk())
                .andReturn();
        String newJwt = objectMapper.readTree(newLogin.getResponse().getContentAsString())
                .get("accessToken").asText();

        UserAccount acc = userAccountRepository.findByEmail(email).orElseThrow();
        acc.setAccountStatus(AccountStatus.SUSPENDED);
        userAccountRepository.save(acc);

        mockMvc.perform(get("/api/v1/users/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + newJwt))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void staffInvitationRedemptionAndRoleEscalationProtection() throws Exception {
        // Seed an owner to issue invitation
        UserAccount owner = userAccountRepository.save(new UserAccount(
                "owner.invite@gullygroom.in", null, "hash",
                UserRole.OWNER, AccountStatus.ACTIVE, true, Instant.now(), Instant.now(), Instant.now()));

        String rawInviteToken = tokenCryptoService.generateOpaqueToken();
        staffInvitationRepository.save(new StaffInvitation(
                UUID.randomUUID(),
                "stylist@gullygroom.in",
                owner.getId(),
                null,
                tokenCryptoService.sha256Hex(rawInviteToken),
                Instant.now().plusSeconds(3600),
                Instant.now()));

        mockMvc.perform(post("/api/v1/auth/staff-invitations/accept")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "token": "%s",
                                  "fullName": "Arjun Patel",
                                  "password": "StaffStrongPassword123!"
                                }
                                """.formatted(rawInviteToken)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("STAFF"))
                .andExpect(jsonPath("$.accountStatus").value("ACTIVE"));

        MvcResult staffLogin = mockMvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"identifier": "stylist@gullygroom.in", "password": "StaffStrongPassword123!"}
                                """))
                .andExpect(status().isOk())
                .andReturn();
        String staffJwt = objectMapper.readTree(staffLogin.getResponse().getContentAsString())
                .get("accessToken").asText();

        // STAFF cannot call ADMIN status endpoint -> 403 Forbidden
        mockMvc.perform(patch("/api/v1/users/" + owner.getId() + "/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + staffJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status": "SUSPENDED", "reason": "Escalation attempt"}
                                """))
                .andExpect(status().isForbidden());
    }

    @Autowired
    private RefreshSessionService adminSessionService;

    @Autowired
    private com.gullygroom.auth.mfa.AdminAllowlistRepository adminAllowlist;

    @Autowired
    private RefreshSessionRepository adminSessions;

    @Test
    void adminPendingAuthorizationAndLiveSessionRevocation() throws Exception {
        String email = "admin-security-" + UUID.randomUUID() + "@example.org";
        Instant now = Instant.now();

        UserAccount admin = userAccountRepository.save(new UserAccount(
                email, null, "unused-test-password-hash",
                UserRole.ADMIN, AccountStatus.ACTIVE, true,
                now, now, now));

        var entry = new com.gullygroom.auth.mfa.AdminAllowlistEntry();
        entry.setEmail(email);
        entry.setActive(true);
        adminAllowlist.save(entry);

        var request = new org.springframework.mock.web.MockHttpServletRequest();
        request.setRemoteAddr("127.0.0.1");

        var pending = adminSessionService.createInitialSession(admin, request);

        String pendingJwt = pending.accessToken();

        mockMvc.perform(get("/api/v1/admin/mfa/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + pendingJwt))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/admin/finance/reconciliation")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + pendingJwt))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/users/me/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + pendingJwt))
                .andExpect(status().isForbidden());

        var refreshed = mockMvc.perform(post("/api/v1/auth/refresh")
                        .with(csrf())
                        .cookie(new Cookie("gg_refresh_token", pending.rawRefreshToken())))
                .andExpect(status().isOk())
                .andReturn();

        String refreshedJwt = objectMapper.readTree(
                refreshed.getResponse().getContentAsString())
                .get("accessToken").asText();

        mockMvc.perform(get("/api/v1/admin/mfa/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + pendingJwt))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/admin/mfa/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + refreshedJwt))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/admin/finance/reconciliation")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + refreshedJwt))
                .andExpect(status().isForbidden());

        entry.setActive(false);
        adminAllowlist.save(entry);

        Cookie blockedRefreshCookie =
                refreshed.getResponse().getCookie("gg_refresh_token");
        assertThat(blockedRefreshCookie).isNotNull();

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .with(csrf())
                        .cookie(blockedRefreshCookie))
                .andExpect(status().isUnauthorized());

        entry.setActive(true);
        adminAllowlist.save(entry);

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .with(csrf())
                        .cookie(blockedRefreshCookie))
                .andExpect(status().isUnauthorized());


        mockMvc.perform(get("/api/v1/admin/mfa/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + refreshedJwt))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void phase08bCustomerAbAndDtoAbuseMatrix() throws Exception {
        String suffix = UUID.randomUUID().toString();
        Instant now = Instant.now();
        UserAccount owner = userAccountRepository.save(new UserAccount("m-owner-" + suffix + "@example.invalid", null,
                "unused-test-password-hash", UserRole.OWNER, AccountStatus.ACTIVE, true, now, now, now));
        UserAccount staff = userAccountRepository.save(new UserAccount("m-staff-" + suffix + "@example.invalid", null,
                "unused-test-password-hash", UserRole.STAFF, AccountStatus.ACTIVE, true, now, now, now));
        UserAccount customerA = userAccountRepository.save(new UserAccount("m-a-" + suffix + "@example.invalid", null,
                "unused-test-password-hash", UserRole.CUSTOMER, AccountStatus.ACTIVE, true, now, now, now));
        UserAccount customerB = userAccountRepository.save(new UserAccount("m-b-" + suffix + "@example.invalid", null,
                "unused-test-password-hash", UserRole.CUSTOMER, AccountStatus.ACTIVE, true, now, now, now));

        jdbc.update("insert into user_profiles(user_id,full_name) values(?,?),(?,?),(?,?),(?,?)",
                owner.getId(), "Owner", staff.getId(), "Staff", customerA.getId(), "Customer A", customerB.getId(), "Customer B");

        var req = new org.springframework.mock.web.MockHttpServletRequest();
        req.setRemoteAddr("127.0.0.1");
        String ownerBearer = "Bearer " + adminSessionService.createInitialSession(owner, req).accessToken();
        String staffBearer = "Bearer " + adminSessionService.createInitialSession(staff, req).accessToken();
        String bearerA = "Bearer " + adminSessionService.createInitialSession(customerA, req).accessToken();
        String bearerB = "Bearer " + adminSessionService.createInitialSession(customerB, req).accessToken();

        // Active sessions work for all three roles
        mockMvc.perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, bearerA)).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, ownerBearer)).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, staffBearer)).andExpect(status().isOk());

        // Create shop, staff, chair, service, visit for A, notification for A
        Long shopId = jdbc.queryForObject(
                "insert into shops(public_id,owner_user_id,name,slug,shop_type,status) values(gen_random_uuid(),?,'Matrix Studio',?,'GENTS','ACTIVE') returning id",
                Long.class, owner.getId(), "matrix-" + suffix);
        Long staffId = jdbc.queryForObject(
                "insert into shop_staff(shop_id,user_id,display_name,status) values(?,?,'Staff','ACTIVE') returning id",
                Long.class, shopId, staff.getId());
        Long chairId = jdbc.queryForObject(
                "insert into shop_chairs(shop_id,number,name,status) values(?,1,'Chair 1','ACTIVE') returning id",
                Long.class, shopId);
        Long serviceId = jdbc.queryForObject(
                "insert into shop_services(shop_id,name,category,price,duration,buffer,status) values(?,'Haircut','HAIR',500.00,30,5,'ACTIVE') returning id",
                Long.class, shopId);
        UUID visitId = UUID.randomUUID();
        jdbc.update(
                "insert into gg_visits(id,customer,shop,staff,chair,service,starts,finishes,released,price,token,notes,state,deadline) values(?,?,?,?,?,?,now() + interval '1 day',now() + interval '25 hours',now() + interval '25 hours',500.00,100,'','PAY',now() + interval '1 hour')",
                visitId, customerA.getId(), shopId, staffId, chairId, serviceId);
        Long notifId = jdbc.queryForObject(
                "insert into booking_inbox(recipient,shop,visit,audience,event,occurrence,title,message,metadata) values(?,?,?,'CUSTOMER','CONFIRMED','1','Test','Body','{}'::jsonb) returning id",
                Long.class, customerA.getId(), shopId, visitId);
        UUID mediaId = UUID.randomUUID();
        jdbc.update("insert into media_assets(id,provider,object_key,actor,kind,target,state,expires) values(?,'fixture',?,?,'AVATAR',?,'PENDING',now()+interval '5 minutes')",
                mediaId, "fixture-" + mediaId, customerA.getId(), customerA.getId());

        String sessionIdA = jdbc.queryForObject(
                "select id::text from refresh_sessions where user_id=? and revoked_at is null limit 1",
                String.class, customerA.getId());

        // 1. Customer B cannot delete Customer A's session
        mockMvc.perform(delete("/api/v1/users/me/sessions/" + sessionIdA)
                        .header(HttpHeaders.AUTHORIZATION, bearerB).with(csrf()))
                .andExpect(status().is4xxClientError());
        assertThat(jdbc.queryForObject("select revoked_at is null from refresh_sessions where id=?::uuid", Boolean.class, sessionIdA)).isTrue();

        // 2. Customer B cannot cancel or reschedule Customer A's visit
        mockMvc.perform(post("/api/v1/visits/" + visitId + "/cancel")
                        .header(HttpHeaders.AUTHORIZATION, bearerB).with(csrf()))
                .andExpect(status().is4xxClientError());
        mockMvc.perform(post("/api/v1/visits/" + visitId + "/reschedule")
                        .header(HttpHeaders.AUTHORIZATION, bearerB).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"time\":\"2027-01-01T10:00:00Z\"}"))
                .andExpect(status().is4xxClientError());
        assertThat(jdbc.queryForObject("select state from gg_visits where id=?", String.class, visitId)).isEqualTo("PAY");

        // 3. Customer B cannot verify Customer A's payment
        mockMvc.perform(post("/api/v1/visits/" + visitId + "/verify")
                        .header(HttpHeaders.AUTHORIZATION, bearerB).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"razorpay_order_id\":\"order_123\",\"razorpay_payment_id\":\"pay_123\",\"razorpay_signature\":\"bad\"}"))
                .andExpect(status().is4xxClientError());
        assertThat(jdbc.queryForObject("select state from gg_visits where id=?", String.class, visitId)).isEqualTo("PAY");

        // 4. Customer B cannot mark Customer A's notification as read
        mockMvc.perform(post("/api/v1/notifications/" + notifId + "/read")
                        .header(HttpHeaders.AUTHORIZATION, bearerB).with(csrf()))
                .andExpect(status().isForbidden());
        assertThat(jdbc.queryForObject("select read_at is null from booking_inbox where id=?", Boolean.class, notifId)).isTrue();

        // 5. Customer B cannot access or create review for Customer A's visit
        mockMvc.perform(get("/api/v1/reviews/visits/" + visitId)
                        .header(HttpHeaders.AUTHORIZATION, bearerB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(false));
        mockMvc.perform(post("/api/v1/reviews/visits/" + visitId + "/SHOP")
                        .header(HttpHeaders.AUTHORIZATION, bearerB).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rating\":5,\"comment\":\"hack\"}"))
                .andExpect(status().is4xxClientError());

        // 6. Customer B cannot finish or delete Customer A's private media
        mockMvc.perform(post("/api/v1/media/" + mediaId + "/finish")
                        .header(HttpHeaders.AUTHORIZATION, bearerB).with(csrf())
                        .contentType(MediaType.APPLICATION_OCTET_STREAM)
                        .content(new byte[]{1, 2, 3}))
                .andExpect(status().is4xxClientError());
        mockMvc.perform(delete("/api/v1/media/" + mediaId)
                        .header(HttpHeaders.AUTHORIZATION, bearerB).with(csrf()))
                .andExpect(status().is4xxClientError());
        assertThat(jdbc.queryForObject("select state from media_assets where id=?", String.class, mediaId)).isEqualTo("PENDING");

        // 7. Customer & Staff cannot invoke admin dispute triage or owner-only shop documents
        mockMvc.perform(post("/api/v1/admin/finance/disputes/disp_123/triage")
                        .header(HttpHeaders.AUTHORIZATION, bearerB).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"RESOLVE\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/owner/shops/" + shopId + "/documents")
                        .header(HttpHeaders.AUTHORIZATION, staffBearer))
                .andExpect(status().isForbidden());

        // 8. Mass-assignment / DTO abuse on PATCH /api/v1/users/me
        mockMvc.perform(patch("/api/v1/users/me")
                        .header(HttpHeaders.AUTHORIZATION, bearerB).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Updated B\",\"role\":\"ADMIN\",\"status\":\"SUSPENDED\",\"emailVerified\":false,\"id\":999999}"))
                .andExpect(status().isOk());
        UserAccount reloadedB = userAccountRepository.findById(customerB.getId()).orElseThrow();
        assertThat(reloadedB.getRole()).isEqualTo(UserRole.CUSTOMER);
        assertThat(reloadedB.getAccountStatus()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(reloadedB.isEmailVerified()).isTrue();
    }
}
