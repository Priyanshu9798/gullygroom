package com.gullygroom.auth.mfa;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.gullygroom.auth.AuthAuditService;
import com.gullygroom.auth.RefreshSessionService;
import com.gullygroom.security.JwtTokenService;
import com.gullygroom.security.JwtUserStatusConverter;
import com.gullygroom.security.RedisRateLimiter;
import com.gullygroom.security.TrustedProxyIpResolver;
import com.gullygroom.user.AccountStatus;
import com.gullygroom.user.UserAccount;
import com.gullygroom.user.UserAccountRepository;
import com.gullygroom.user.UserRole;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;

class AdminMfaSecurityTest {

    @Test
    void totpServiceRejectsMissingOrShortEncryptionKey() {
        assertThrows(IllegalStateException.class, () -> new TotpService(""));
        assertThrows(IllegalStateException.class, () -> new TotpService("short"));
    }

    @Test
    void totpEncryptionRoundTripUsesRandomIv() {
        TotpService service = new TotpService("test-mfa-encryption-key-32-bytes!");
        String secret = service.generateSecret();
        String enc1 = service.encryptSecret(secret);
        String enc2 = service.encryptSecret(secret);

        assertNotEquals(enc1, enc2);
        assertEquals(secret, service.decryptSecret(enc1));
        assertEquals(secret, service.decryptSecret(enc2));
    }

    @Test
    void totpOtpAuthUriIncludesIssuerAndAccount() {
        TotpService service = new TotpService("test-mfa-encryption-key-32-bytes!");
        String secret = service.generateSecret();
        String uri = service.buildOtpAuthUri("GullyGroom", "admin@gullygroom.in", secret);

        assertTrue(uri.startsWith("otpauth://totp/GullyGroom:admin%40gullygroom.in?secret=" + secret));
        assertTrue(uri.contains("issuer=GullyGroom"));
    }

    @Test
    void totpRejectsInvalidAndReplayedCodes() {
        TotpService service = new TotpService("test-mfa-encryption-key-32-bytes!");
        String secret = service.generateSecret();
        Instant now = Instant.ofEpochSecond(1_700_000_000L);

        assertEquals(-1L, service.verifyCode(secret, "abcdef", now, -1L));
        long currentStep = now.getEpochSecond() / 30L;
        assertEquals(-1L, service.verifyCode(secret, "000000", now, currentStep + 10));
    }

    @Test
    void passwordOnlyAdminJwtCannotReceiveRoleAdmin() {
        UserAccount admin = mock(UserAccount.class);
        when(admin.getId()).thenReturn(1L);
        when(admin.getRole()).thenReturn(UserRole.ADMIN);
        when(admin.isEligibleForAuthentication()).thenReturn(true);
        when(admin.getAccountStatus()).thenReturn(AccountStatus.ACTIVE);
        when(admin.getPasswordChangedAt()).thenReturn(Instant.ofEpochMilli(1000L));

        UserAccountRepository repo = mock(UserAccountRepository.class);
        when(repo.findById(1L)).thenReturn(Optional.of(admin));

        String email = "admin-test@gullygroom.in";
        when(admin.getEmail()).thenReturn(email);

        var sessionId = java.util.UUID.randomUUID();

        var sessions = mock(
                com.gullygroom.auth.RefreshSessionRepository.class);

        var allowlist = mock(AdminAllowlistRepository.class);

        var allowedEntry = mock(AdminAllowlistEntry.class);

        when(allowlist.findByEmailIgnoreCaseAndActiveTrue(email))
                .thenReturn(Optional.of(allowedEntry));

        var session = mock(com.gullygroom.auth.RefreshSession.class);

        when(sessions.findByIdAndUserId(sessionId, 1L))
                .thenReturn(Optional.of(session));

        when(session.isMfaVerified()).thenReturn(true);

        Clock clock = Clock.fixed(
                Instant.ofEpochMilli(3000L), ZoneOffset.UTC);

        JwtUserStatusConverter converter =
                new JwtUserStatusConverter(
                        repo, sessions, allowlist, clock);

        Jwt pendingJwt = Jwt.withTokenValue("t1")
                .header("alg", "RS256")
                .subject("1")
                .claim(JwtTokenService.CLAIM_ROLE, "ADMIN")
                .claim(JwtTokenService.CLAIM_PWD_AT, 2000L)
                .claim("sid", sessionId.toString())
                .claim(JwtTokenService.CLAIM_MFA_VERIFIED, false)
                .build();

        AbstractAuthenticationToken pendingAuth = converter.convert(pendingJwt);
        assertTrue(pendingAuth.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN_MFA_PENDING")));
        assertTrue(pendingAuth.getAuthorities().stream()
                .noneMatch(a -> a.getAuthority().equals("ROLE_ADMIN")));

        Jwt verifiedJwt = Jwt.withTokenValue("t2")
                .header("alg", "RS256")
                .subject("1")
                .claim(JwtTokenService.CLAIM_ROLE, "ADMIN")
                .claim(JwtTokenService.CLAIM_PWD_AT, 2000L)
                .claim("sid", sessionId.toString())
                .claim(JwtTokenService.CLAIM_MFA_VERIFIED, true)
                .build();

        AbstractAuthenticationToken verifiedAuth = converter.convert(verifiedJwt);
        assertTrue(verifiedAuth.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN")));

        // Revoked admin session must be rejected.
        when(session.isRevoked()).thenReturn(true);
        assertThrows(
                org.springframework.security.authentication.InsufficientAuthenticationException.class,
                () -> converter.convert(verifiedJwt));
        when(session.isRevoked()).thenReturn(false);

        // Expired admin session must be rejected.
        when(session.isExpired(clock.instant())).thenReturn(true);
        assertThrows(
                org.springframework.security.authentication.InsufficientAuthenticationException.class,
                () -> converter.convert(verifiedJwt));
        when(session.isExpired(clock.instant())).thenReturn(false);

        // JWT must not override database MFA state.
        when(session.isMfaVerified()).thenReturn(false);
        assertThrows(
                org.springframework.security.authentication.InsufficientAuthenticationException.class,
                () -> converter.convert(verifiedJwt));
        when(session.isMfaVerified()).thenReturn(true);

        // Missing admin session must be rejected.
        when(sessions.findByIdAndUserId(sessionId, 1L))
                .thenReturn(Optional.empty());
        assertThrows(
                org.springframework.security.authentication.InsufficientAuthenticationException.class,
                () -> converter.convert(verifiedJwt));
        when(sessions.findByIdAndUserId(sessionId, 1L))
                .thenReturn(Optional.of(session));

        // Removing admin from allowlist must block access.
        when(allowlist.findByEmailIgnoreCaseAndActiveTrue(email))
                .thenReturn(Optional.empty());
        assertThrows(
                org.springframework.security.authentication.InsufficientAuthenticationException.class,
                () -> converter.convert(verifiedJwt));
        assertThrows(
                org.springframework.security.authentication.InsufficientAuthenticationException.class,
                () -> converter.convert(pendingJwt));
    }

    @Test
    void requireFreshMfaEnforces300SecondWindow() {
        Instant now = Instant.ofEpochSecond(1_700_000_000L);
        Clock fixedClock = Clock.fixed(now, ZoneOffset.UTC);

        AdminMfaService service = new AdminMfaService(
                mock(AdminMfaCredentialRepository.class),
                mock(AdminMfaRecoveryCodeRepository.class),
                mock(AdminAllowlistRepository.class),
                mock(UserAccountRepository.class),
                new TotpService("test-mfa-encryption-key-32-bytes!"),
                mock(PasswordEncoder.class),
                mock(RefreshSessionService.class),
                mock(RedisRateLimiter.class),
                mock(TrustedProxyIpResolver.class),
                mock(AuthAuditService.class),
                fixedClock);

        Jwt staleJwt = Jwt.withTokenValue("stale")
                .header("alg", "RS256")
                .subject("1")
                .claim(JwtTokenService.CLAIM_MFA_VERIFIED, true)
                .claim(JwtTokenService.CLAIM_MFA_AUTH_TIME, now.minusSeconds(301).toEpochMilli())
                .build();
        assertThrows(AccessDeniedException.class, () -> service.requireFreshMfa(staleJwt));

        Jwt freshJwt = Jwt.withTokenValue("fresh")
                .header("alg", "RS256")
                .subject("1")
                .claim(JwtTokenService.CLAIM_MFA_VERIFIED, true)
                .claim(JwtTokenService.CLAIM_MFA_AUTH_TIME, now.minusSeconds(60).toEpochMilli())
                .build();
        assertDoesNotThrow(() -> service.requireFreshMfa(freshJwt));

        Jwt futureJwt = Jwt.withTokenValue("future")
                .header("alg", "RS256")
                .subject("1")
                .claim(JwtTokenService.CLAIM_MFA_VERIFIED, true)
                .claim(JwtTokenService.CLAIM_MFA_AUTH_TIME,
                        now.plusSeconds(60).toEpochMilli())
                .build();

        assertThrows(AccessDeniedException.class,
                () -> service.requireFreshMfa(futureJwt));
    }
}
