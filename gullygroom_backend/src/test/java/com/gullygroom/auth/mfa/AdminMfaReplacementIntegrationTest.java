package com.gullygroom.auth.mfa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gullygroom.auth.RefreshSessionService;
import com.gullygroom.auth.CapturingNotificationTestConfig;
import com.gullygroom.auth.AuthAuditEventRepository;
import com.gullygroom.common.exception.RateLimitExceededException;
import com.gullygroom.user.AccountStatus;
import com.gullygroom.user.UserAccount;
import com.gullygroom.user.UserAccountRepository;
import com.gullygroom.user.UserRole;
import java.nio.ByteBuffer;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.springframework.jdbc.core.JdbcTemplate;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import jakarta.servlet.http.Cookie;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@ActiveProfiles("test")
@Import(CapturingNotificationTestConfig.class)
class AdminMfaReplacementIntegrationTest {
    @Container @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.12-alpine");
    @Container
    static GenericContainer<?> redis = new GenericContainer<>("redis:7.4.12-alpine").withExposedPorts(6379);

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry r) {
        r.add("spring.data.redis.host", redis::getHost);
        r.add("spring.data.redis.port", () -> redis.getMappedPort(6379));
        r.add("spring.data.redis.password", () -> "");
    }

    @Autowired MockMvc mockMvc;
    @Autowired UserAccountRepository users;
    @Autowired AdminAllowlistRepository allowlist;
    @Autowired AdminMfaService mfa;
    @Autowired AdminMfaCredentialRepository credentials;
    @Autowired AdminMfaRecoveryCodeRepository recoveryCodes;
    @Autowired AdminMfaReplacementChallengeRepository challenges;
    @Autowired AdminMfaReplacementCleanup cleanup;
    @Autowired RefreshSessionService sessions;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired com.gullygroom.auth.mfa.TotpService totp;
    @Autowired CapturingNotificationTestConfig.CapturingEmailSender emailSender;
    @Autowired AuthAuditEventRepository auditEvents;
    @Autowired JdbcTemplate jdbc;

    private UserAccount admin;
    private MockHttpServletRequest request;
    private RefreshSessionService.IssuedTokens pending;
    private String oldSecret;

    @BeforeEach
    void fixture() {
        Instant now = Instant.now();
        String email = "replacement-" + UUID.randomUUID() + "@example.org";
        admin = users.save(new UserAccount(email, null, passwordEncoder.encode("Current-password-7"), UserRole.ADMIN,
                AccountStatus.ACTIVE, true, now, now, now));
        AdminAllowlistEntry entry = new AdminAllowlistEntry(); entry.setEmail(email); entry.setActive(true); allowlist.save(entry);
        request = new MockHttpServletRequest(); request.setRemoteAddr("192.0.2." + (admin.getId() % 254 + 1));
        pending = sessions.createInitialSession(admin, request);
        oldSecret = totp.generateSecret();
        AdminMfaCredential credential = new AdminMfaCredential();
        credential.setUserId(admin.getId()); credential.setEncryptedSecret(totp.encryptSecret(oldSecret));
        credential.setEnabled(true); credential.setLastUsedStep(-1L); credential.setEnrolledAt(now); credential.setUpdatedAt(now);
        credentials.save(credential);
    }

    @Test
    void passwordAndCurrentTotpReplacementRevokesOldAuthenticatorAndNotifies() {
        UUID sessionId = pending.session().getId();
        var started = mfa.startReplacement(admin.getId(), sessionId, "Current-password-7", code(oldSecret), null, request);
        var result = mfa.confirmReplacement(admin.getId(), sessionId, started.challengeId(), code(started.secret()), request);
        assertThat(result.recoveryCodes()).hasSize(8);
        assertThatThrownBy(() -> mfa.verifyTotp(admin.getId(), code(oldSecret), request)).isInstanceOf(RuntimeException.class);
        assertThat(mfa.verifyTotp(admin.getId(), code(started.secret()), request)).isNotNull();
        assertThat(credentials.findById(admin.getId()).orElseThrow().getEncryptedSecret())
                .isNotEqualTo(totp.encryptSecret(oldSecret));
        assertThat(challenges.findById(started.challengeId()).orElseThrow().getConsumedAt()).isNotNull();
        assertThat(emailSender.lastMessage().to()).isEqualTo(admin.getEmail());
        assertThat(emailSender.lastMessage().textBody().contains(started.secret())).isFalse();
        assertThatThrownBy(() -> mfa.confirmReplacement(admin.getId(), sessionId, started.challengeId(), code(started.secret()), request))
                .isInstanceOf(org.springframework.security.authentication.BadCredentialsException.class);
    }

    @Test
    void wrongPasswordAndCrossSessionAreRejectedAndCancellationPreservesCredential() {
        UUID sessionId = pending.session().getId();
        assertThatThrownBy(() -> mfa.startReplacement(admin.getId(), sessionId, "wrong", code(oldSecret), null, request))
                .isInstanceOf(RuntimeException.class);
        var started = mfa.startReplacement(admin.getId(), sessionId, "Current-password-7", code(oldSecret), null, request);
        assertThatThrownBy(() -> mfa.confirmReplacement(admin.getId(), UUID.randomUUID(), started.challengeId(), code(started.secret()), request))
                .isInstanceOf(RuntimeException.class);
        UserAccount other = users.save(new UserAccount("other-" + UUID.randomUUID() + "@example.org", null,
                passwordEncoder.encode("Current-password-7"), UserRole.ADMIN, AccountStatus.ACTIVE, true,
                Instant.now(), Instant.now(), Instant.now()));
        assertThatThrownBy(() -> mfa.confirmReplacement(other.getId(), sessionId, started.challengeId(), code(started.secret()), request))
                .isInstanceOf(org.springframework.security.authentication.BadCredentialsException.class);
        mfa.cancelReplacement(admin.getId(), sessionId, started.challengeId(), request);
        assertThat(totp.decryptSecret(credentials.findById(admin.getId()).orElseThrow().getEncryptedSecret()))
                .isEqualTo(oldSecret);
    }

    @Test
    void csrfIsRequiredForReplacementEndpoint() throws Exception {
        mockMvc.perform(post("/api/v1/admin/mfa/replacement/start")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + pending.accessToken())
                .contentType("application/json")
                .content("{\"currentPassword\":\"Current-password-7\",\"currentCode\":\"000000\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/admin/mfa/replacement/start").with(csrf())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + pending.accessToken())
                .contentType("application/json")
                .content("{\"currentPassword\":\"Current-password-7\",\"currentCode\":\"000000\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void expiredChallengesAreRejectedAndCleanupIsIdempotent() {
        var started = mfa.startReplacement(admin.getId(), pending.session().getId(), "Current-password-7", code(oldSecret), null, request);
        var challenge = challenges.findById(started.challengeId()).orElseThrow();
        challenge.setExpiresAt(Instant.now().minusSeconds(1)); challenges.save(challenge);
        assertThatThrownBy(() -> mfa.confirmReplacement(admin.getId(), pending.session().getId(), started.challengeId(), code(started.secret()), request))
                .isInstanceOf(RuntimeException.class);
        assertThat(challenges.findById(started.challengeId())).isPresent();
        assertThat(cleanup.removeExpiredChallenges()).isEqualTo(1);
        assertThat(cleanup.removeExpiredChallenges()).isZero();
        assertThat(credentials.findById(admin.getId()).orElseThrow().isEnabled()).isTrue();
    }

    @Test
    void recoveryAuthorizedReplacementConsumesOldCodeAndReturnsUsableNewCode() {
        String oldRecovery = "OLD-RECOVERY-1";
        AdminMfaRecoveryCode stored = new AdminMfaRecoveryCode();
        stored.setUserId(admin.getId()); stored.setCodeHash(passwordEncoder.encode(oldRecovery)); stored.setCreatedAt(Instant.now());
        recoveryCodes.save(stored);

        var started = mfa.startReplacement(admin.getId(), pending.session().getId(), "Current-password-7", null, oldRecovery, request);
        var result = mfa.confirmReplacement(admin.getId(), pending.session().getId(), started.challengeId(), code(started.secret()), request);
        assertThatThrownBy(() -> mfa.verifyRecoveryCode(admin.getId(), oldRecovery, request)).isInstanceOf(RuntimeException.class);
        assertThat(mfa.verifyRecoveryCode(admin.getId(), result.recoveryCodes().get(0), request)).isNotNull();
    }

    @Test
    void notificationFailureDoesNotUndoCredentialReplacementOrSessionRevocation() {
        emailSender.failNextSend();
        var started = mfa.startReplacement(admin.getId(), pending.session().getId(), "Current-password-7", code(oldSecret), null, request);
        var result = mfa.confirmReplacement(admin.getId(), pending.session().getId(), started.challengeId(), code(started.secret()), request);
        assertThat(result.tokens().accessToken()).isNotBlank();
        assertThatThrownBy(() -> mfa.verifyTotp(admin.getId(), code(oldSecret), request)).isInstanceOf(RuntimeException.class);
    }

    @Test
    void startingReplacementReplacesOnlyTheUsersActiveChallenge() {
        var first = mfa.startReplacement(admin.getId(), pending.session().getId(), "Current-password-7", code(oldSecret), null, request);
        String recovery = "RESTART-RECOVERY";
        AdminMfaRecoveryCode stored = new AdminMfaRecoveryCode();
        stored.setUserId(admin.getId()); stored.setCodeHash(passwordEncoder.encode(recovery)); stored.setCreatedAt(Instant.now());
        recoveryCodes.save(stored);
        var second = mfa.startReplacement(admin.getId(), pending.session().getId(), "Current-password-7", null, recovery, request);
        assertThat(challenges.findById(first.challengeId())).isEmpty();
        assertThat(challenges.findById(second.challengeId()).orElseThrow().getConsumedAt()).isNull();
    }

    @Test
    void concurrentConfirmationAllowsExactlyOneSuccessfulReplacement() throws Exception {
        var started = mfa.startReplacement(admin.getId(), pending.session().getId(), "Current-password-7", code(oldSecret), null, request);
        var executor = Executors.newFixedThreadPool(2);
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        try {
            Callable<Boolean> confirm = () -> {
                MockHttpServletRequest independent = new MockHttpServletRequest(); independent.setRemoteAddr("127.0.0.1");
                ready.countDown();
                if (!start.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Workers did not start together");
                try { mfa.confirmReplacement(admin.getId(), pending.session().getId(), started.challengeId(), code(started.secret()), independent); return true; }
                catch (RuntimeException expected) { return false; }
            };
            var first = executor.submit(confirm);
            var second = executor.submit(confirm);
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            assertThat(List.of(first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS)).stream()
                    .filter(Boolean::booleanValue).count()).isEqualTo(1);
            assertThatThrownBy(() -> mfa.confirmReplacement(admin.getId(), pending.session().getId(), started.challengeId(), code(started.secret()), request))
                    .isInstanceOf(RuntimeException.class);
        } finally { start.countDown(); executor.shutdownNow(); }
    }

    @Test
    void previousAccessAndRefreshTokensAreRejectedAfterReplacement() throws Exception {
        var oldSession = sessions.createMfaVerifiedSession(admin, request, Instant.now());
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/admin/finance/reconciliation")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + oldSession.accessToken())).andExpect(status().isOk());
        var started = mfa.startReplacement(admin.getId(), oldSession.session().getId(), "Current-password-7", code(oldSecret), null, request);
        mfa.confirmReplacement(admin.getId(), oldSession.session().getId(), started.challengeId(), code(started.secret()), request);
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/admin/finance/reconciliation")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + oldSession.accessToken())).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/auth/refresh").with(csrf())
                .cookie(new Cookie("gg_refresh_token", oldSession.rawRefreshToken()))).andExpect(status().isUnauthorized());
    }

    @Test
    void replacementFailedAttemptLimitIsEnforced() {
        var started = mfa.startReplacement(admin.getId(), pending.session().getId(), "Current-password-7", code(oldSecret), null, request);
        for (int i = 1; i <= 5; i++) {
            assertThatThrownBy(() -> mfa.confirmReplacement(admin.getId(), pending.session().getId(), started.challengeId(), "000000", request))
                    .isInstanceOf(org.springframework.security.authentication.BadCredentialsException.class);
            assertThat(challenges.findById(started.challengeId()).orElseThrow().getAttempts()).isEqualTo(i);
        }
        assertThatThrownBy(() -> mfa.confirmReplacement(admin.getId(), pending.session().getId(), started.challengeId(), code(started.secret()), request))
                .isInstanceOf(org.springframework.security.authentication.BadCredentialsException.class);
        assertThat(totp.decryptSecret(credentials.findById(admin.getId()).orElseThrow().getEncryptedSecret())).isEqualTo(oldSecret);
        assertThat(auditEvents.findTop20ByUserIdOrderByCreatedAtDesc(admin.getId()).stream()
                .filter(e -> "ADMIN_MFA_REPLACEMENT_CONFIRM_FAILED".equals(e.getEventType())).count()).isEqualTo(5);
    }

    @Test
    void replacementPersistenceFailureRollsBackCredentialRecoveryAndSessionChanges() {
        String oldRecovery = "ROLLBACK-RECOVERY-" + UUID.randomUUID().toString().toUpperCase();
        AdminMfaRecoveryCode stored = new AdminMfaRecoveryCode();
        stored.setUserId(admin.getId()); stored.setCodeHash(passwordEncoder.encode(oldRecovery)); stored.setCreatedAt(Instant.now());
        stored = recoveryCodes.save(stored);
        Long recoveryId = stored.getId();
        var started = mfa.startReplacement(admin.getId(), pending.session().getId(), "Current-password-7", null, oldRecovery, request);
        Integer sessionsBefore = jdbc.queryForObject("select count(*) from refresh_sessions where user_id = ?", Integer.class, admin.getId());
        Integer codesBefore = jdbc.queryForObject("select count(*) from admin_mfa_recovery_codes where user_id = ?", Integer.class, admin.getId());
        jdbc.execute("create function phase07_reject_recovery_insert() returns trigger language plpgsql as $$ begin raise exception 'test-only recovery insert failure'; end $$");
        jdbc.execute("create trigger phase07_reject_recovery_insert before insert on admin_mfa_recovery_codes for each row when (NEW.user_id = "
                + admin.getId() + ") execute function phase07_reject_recovery_insert()");
        try {
            assertThatThrownBy(() -> mfa.confirmReplacement(admin.getId(), pending.session().getId(), started.challengeId(), code(started.secret()), request))
                    .isInstanceOf(RuntimeException.class);
        } finally {
            jdbc.execute("drop trigger phase07_reject_recovery_insert on admin_mfa_recovery_codes");
            jdbc.execute("drop function phase07_reject_recovery_insert()");
        }
        assertThat(jdbc.queryForObject("select encrypted_secret from admin_mfa_credentials where user_id = ?", String.class, admin.getId()))
                .isEqualTo(credentials.findById(admin.getId()).orElseThrow().getEncryptedSecret());
        assertThat(totp.decryptSecret(credentials.findById(admin.getId()).orElseThrow().getEncryptedSecret())).isEqualTo(oldSecret);
        assertThat(jdbc.queryForObject("select count(*) from admin_mfa_recovery_codes where user_id = ?", Integer.class, admin.getId())).isEqualTo(codesBefore);
        assertThat(jdbc.queryForObject("select used_at from admin_mfa_recovery_codes where id = ?", java.sql.Timestamp.class, recoveryId)).isNull();
        assertThat(jdbc.queryForObject("select count(*) from refresh_sessions where user_id = ?", Integer.class, admin.getId())).isEqualTo(sessionsBefore);
        assertThat(jdbc.queryForObject("select consumed_at from admin_mfa_replacement_challenges where id = ?", java.sql.Timestamp.class, started.challengeId())).isNull();
        assertThat(mfa.verifyTotp(admin.getId(), code(oldSecret), request)).isNotNull();
    }

    @Test
    void replacementRateLimitRejectsExcessiveStartsWithoutChangingCredentials() {
        String recovery = "RATE-RECOVERY-" + UUID.randomUUID().toString().toUpperCase();
        AdminMfaRecoveryCode stored = new AdminMfaRecoveryCode();
        stored.setUserId(admin.getId()); stored.setCodeHash(passwordEncoder.encode(recovery)); stored.setCreatedAt(Instant.now());
        recoveryCodes.save(stored);
        var started = mfa.startReplacement(admin.getId(), pending.session().getId(), "Current-password-7", null, recovery, request);
        for (int i = 1; i < 20; i++)
            started = mfa.startReplacement(admin.getId(), pending.session().getId(), "Current-password-7", null, recovery, request);
        assertThatThrownBy(() -> mfa.startReplacement(admin.getId(), pending.session().getId(), "Current-password-7", null, recovery, request))
                .isInstanceOf(RateLimitExceededException.class);
        assertThat(challenges.findById(started.challengeId())).isPresent();
        assertThat(totp.decryptSecret(credentials.findById(admin.getId()).orElseThrow().getEncryptedSecret())).isEqualTo(oldSecret);
    }

    @Test
    void replacementAuditEventsPersistWithoutCredentialMaterial() {
        String oldRecovery = "AUDIT-RECOVERY-" + UUID.randomUUID().toString().toUpperCase();
        AdminMfaRecoveryCode stored = new AdminMfaRecoveryCode();
        stored.setUserId(admin.getId()); stored.setCodeHash(passwordEncoder.encode(oldRecovery)); stored.setCreatedAt(Instant.now());
        recoveryCodes.save(stored);
        var cancelled = mfa.startReplacement(admin.getId(), pending.session().getId(), "Current-password-7", null, oldRecovery, request);
        mfa.cancelReplacement(admin.getId(), pending.session().getId(), cancelled.challengeId(), request);
        var started = mfa.startReplacement(admin.getId(), pending.session().getId(), "Current-password-7", null, oldRecovery, request);
        var confirmed = mfa.confirmReplacement(admin.getId(), pending.session().getId(), started.challengeId(), code(started.secret()), request);
        var events = auditEvents.findTop20ByUserIdOrderByCreatedAtDesc(admin.getId());
        assertThat(events.stream().map(e -> e.getEventType()).toList()).contains(
                "ADMIN_MFA_RECOVERY_REPLACEMENT_STARTED", "ADMIN_MFA_REPLACEMENT_CANCELLED", "ADMIN_MFA_REPLACEMENT_CONFIRMED");
        String persisted = events.stream().map(e -> String.valueOf(e.getIdentifierMasked()) + e.getDetail() + e.getUserAgent()
                + e.getCorrelationId()).reduce("", String::concat);
        for (String forbidden : List.of("Current-password-7", oldRecovery, oldSecret, started.secret(),
                confirmed.tokens().accessToken(), confirmed.tokens().rawRefreshToken(), confirmed.recoveryCodes().get(0))) {
            assertThat(persisted.contains(forbidden)).isFalse();
        }
    }

    @Test
    void cleanupKeepsUnexpiredChallengeAndActiveCredential() {
        var started = mfa.startReplacement(admin.getId(), pending.session().getId(), "Current-password-7", code(oldSecret), null, request);
        assertThat(cleanup.removeExpiredChallenges()).isZero();
        assertThat(challenges.findById(started.challengeId())).isPresent();
        assertThat(totp.decryptSecret(credentials.findById(admin.getId()).orElseThrow().getEncryptedSecret())).isEqualTo(oldSecret);
    }

    @Test
    void suspendedNonAdminAndNonAllowlistedAccountsCannotStartReplacement() {
        jdbc.update("update users set account_status='SUSPENDED' where id=?", admin.getId());
        assertThatThrownBy(() -> mfa.startReplacement(admin.getId(), pending.session().getId(), "Current-password-7", code(oldSecret), null, request))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        jdbc.update("update users set account_status='ACTIVE',role='CUSTOMER' where id=?", admin.getId());
        assertThatThrownBy(() -> mfa.startReplacement(admin.getId(), pending.session().getId(), "Current-password-7", code(oldSecret), null, request))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        jdbc.update("update users set role='ADMIN' where id=?", admin.getId());
        jdbc.update("update admin_allowlist set active=false where email=?", admin.getEmail());
        assertThatThrownBy(() -> mfa.startReplacement(admin.getId(), pending.session().getId(), "Current-password-7", code(oldSecret), null, request))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        assertThat(jdbc.queryForObject("select count(*) from admin_mfa_replacement_challenges where user_id=?", Integer.class, admin.getId())).isZero();
    }

    @Test
    void changedCredentialVersionRejectsPendingChallengeWithoutReplacingSecret() {
        var started = mfa.startReplacement(admin.getId(), pending.session().getId(), "Current-password-7", code(oldSecret), null, request);
        jdbc.update("update admin_mfa_credentials set updated_at=updated_at+interval '1 second' where user_id=?", admin.getId());
        assertThatThrownBy(() -> mfa.confirmReplacement(admin.getId(), pending.session().getId(), started.challengeId(), code(started.secret()), request))
                .isInstanceOf(org.springframework.security.authentication.BadCredentialsException.class);
        assertThat(totp.decryptSecret(credentials.findById(admin.getId()).orElseThrow().getEncryptedSecret())).isEqualTo(oldSecret);
        assertThat(challenges.findById(started.challengeId()).orElseThrow().getConsumedAt()).isNull();
    }

    @Test
    void settlementReconciliationRequiresFreshAdministratorMfa() throws Exception {
        var stale = sessions.createMfaVerifiedSession(admin, request, Instant.now().minusSeconds(600));
        mockMvc.perform(post("/api/v1/admin/finance/settlements/reconcile").with(csrf())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + stale.accessToken())).andExpect(status().isForbidden());
        var fresh = sessions.createMfaVerifiedSession(admin, request, Instant.now());
        mockMvc.perform(post("/api/v1/admin/finance/settlements/reconcile").with(csrf())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + fresh.accessToken())).andExpect(status().isOk());
    }

    private static String code(String secret) {
        try {
            String normalized = secret.replace("=", "").toUpperCase();
            String alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
            byte[] key = new byte[normalized.length() * 5 / 8];
            long buffer = 0; int bits = 0; int index = 0;
            for (char c : normalized.toCharArray()) {
                buffer = (buffer << 5) | alphabet.indexOf(c); bits += 5;
                if (bits >= 8) { bits -= 8; key[index++] = (byte) ((buffer >> bits) & 255); buffer &= bits == 0 ? 0 : (1L << bits) - 1; }
            }
            long step = Instant.now().getEpochSecond() / 30;
            Mac mac = Mac.getInstance("HmacSHA1"); mac.init(new SecretKeySpec(key, "HmacSHA1"));
            byte[] hash = mac.doFinal(ByteBuffer.allocate(8).putLong(step).array());
            int offset = hash[hash.length - 1] & 15;
            int value = ((hash[offset] & 127) << 24) | ((hash[offset + 1] & 255) << 16) | ((hash[offset + 2] & 255) << 8) | (hash[offset + 3] & 255);
            return String.format("%06d", value % 1_000_000);
        } catch (Exception e) { throw new IllegalStateException(e); }
    }
}
