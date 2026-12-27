package com.gullygroom.auth;

import com.gullygroom.common.exception.ResourceNotFoundException;
import com.gullygroom.config.AuthProperties;
import com.gullygroom.security.JwtTokenService;
import com.gullygroom.security.TokenCryptoService;
import com.gullygroom.security.TrustedProxyIpResolver;
import com.gullygroom.user.UserAccount;
import com.gullygroom.user.UserAccountRepository;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * Manages opaque refresh sessions with rotation, token family tracking, and replay detection.
 */
@Service
public class RefreshSessionService {

    public record IssuedTokens(
            String accessToken,
            long expiresInSeconds,
            String rawRefreshToken,
            RefreshSession session
    ) {
        @Override public String toString() { return "IssuedTokens[redacted]"; }
    }

    private final RefreshSessionRepository sessionRepository;
    private final UserAccountRepository userAccountRepository;
    private final TokenCryptoService tokenCryptoService;
    private final JwtTokenService jwtTokenService;
    private final TrustedProxyIpResolver ipResolver;
    private final AuthAuditService auditService;
    private final AuthProperties authProperties;
    private final Clock clock;
    private final com.gullygroom.auth.mfa.AdminAllowlistRepository allowlistRepository;

    public RefreshSessionService(
            RefreshSessionRepository sessionRepository,
            UserAccountRepository userAccountRepository,
            TokenCryptoService tokenCryptoService,
            JwtTokenService jwtTokenService,
            TrustedProxyIpResolver ipResolver,
            AuthAuditService auditService,
            AuthProperties authProperties,
            Clock clock,
            com.gullygroom.auth.mfa.AdminAllowlistRepository allowlistRepository
    ) {
        this.sessionRepository = sessionRepository;
        this.userAccountRepository = userAccountRepository;
        this.tokenCryptoService = tokenCryptoService;
        this.jwtTokenService = jwtTokenService;
        this.ipResolver = ipResolver;
        this.auditService = auditService;
        this.authProperties = authProperties;
        this.clock = clock;
        this.allowlistRepository = allowlistRepository;
    }

    @Transactional
    public IssuedTokens createInitialSession(UserAccount user, HttpServletRequest request) {
        Instant now = clock.instant();
        UUID sessionId = UUID.randomUUID();
        UUID familyId = UUID.randomUUID();
        String rawRefresh = tokenCryptoService.generateOpaqueToken();
        String tokenHash = tokenCryptoService.sha256Hex(rawRefresh);

        RefreshSession session = new RefreshSession(
                sessionId,
                user.getId(),
                familyId,
                tokenHash,
                extractDeviceLabel(request),
                ipResolver.resolveClientIp(request),
                now.plusSeconds(user.getRole() == com.gullygroom.user.UserRole.ADMIN
                        ? Math.min(authProperties.refresh().ttlSeconds(), 900L)
                        : authProperties.refresh().ttlSeconds()),
                now);
        sessionRepository.save(session);

        String accessToken = jwtTokenService.issueAccessToken(user, session.getId());
        return new IssuedTokens(accessToken,
                user.getRole() == com.gullygroom.user.UserRole.ADMIN
                        ? Math.min(jwtTokenService.accessTokenTtlSeconds(), 900L)
                        : jwtTokenService.accessTokenTtlSeconds(),
                rawRefresh, session);
    }

    @Transactional
    public IssuedTokens createMfaVerifiedSession(
            UserAccount user,
            HttpServletRequest request,
            Instant mfaAuthTime
    ) {
        Instant now = clock.instant();
        UUID sessionId = UUID.randomUUID();
        UUID familyId = UUID.randomUUID();
        String rawRefresh = tokenCryptoService.generateOpaqueToken();
        String tokenHash = tokenCryptoService.sha256Hex(rawRefresh);
        long refreshTtl = user.getRole() == com.gullygroom.user.UserRole.ADMIN
                ? Math.min(authProperties.refresh().ttlSeconds(), 14400L)
                : authProperties.refresh().ttlSeconds();

        RefreshSession session = new RefreshSession(
                sessionId,
                user.getId(),
                familyId,
                tokenHash,
                extractDeviceLabel(request),
                ipResolver.resolveClientIp(request),
                now.plusSeconds(refreshTtl),
                now);
        session.markMfaVerified(mfaAuthTime);
        sessionRepository.save(session);

        String accessToken = jwtTokenService.issueAccessToken(user, session.getId(), true, mfaAuthTime);
        long accessTtl = user.getRole() == com.gullygroom.user.UserRole.ADMIN
                ? Math.min(jwtTokenService.accessTokenTtlSeconds(), 900L)
                : jwtTokenService.accessTokenTtlSeconds();
        return new IssuedTokens(accessToken, accessTtl, rawRefresh, session);
    }

    /**
     * Rotates a refresh token transactionally under pessimistic locking.
     * Reuse of an already-revoked token revokes the entire token family.
     */
    @Transactional(noRollbackFor = InsufficientAuthenticationException.class)
    public IssuedTokens rotateSession(String rawRefreshToken, HttpServletRequest request) {
        if (!StringUtils.hasText(rawRefreshToken)) {
            throw new InsufficientAuthenticationException("Refresh token is missing.");
        }

        Instant now = clock.instant();
        String tokenHash = tokenCryptoService.sha256Hex(rawRefreshToken);
        RefreshSession existing = sessionRepository.findByTokenHashForUpdate(tokenHash)
                .orElseThrow(() -> new InsufficientAuthenticationException("Invalid refresh session."));

        if (existing.isRevoked()) {
            sessionRepository.revokeFamily(existing.getTokenFamilyId(), "REPLAY_DETECTED", now);
            auditService.record(
                    existing.getUserId(),
                    "REFRESH_REPLAY_DETECTED",
                    AuditOutcome.BLOCKED,
                    null,
                    request,
                    "Revoked family=" + existing.getTokenFamilyId());
            throw new InsufficientAuthenticationException(
                    "Refresh token reuse detected. Session family has been revoked.");
        }

        if (existing.isExpired(now)) {
            existing.revoke("EXPIRED", now);
            sessionRepository.save(existing);
            throw new InsufficientAuthenticationException("Refresh session has expired.");
        }

        UserAccount user = userAccountRepository.findById(existing.getUserId())
                .orElseThrow(() -> new InsufficientAuthenticationException("Account not found."));

        if (!user.isEligibleForAuthentication()) {
            sessionRepository.revokeAllForUser(user.getId(), "ACCOUNT_INACTIVE", now);
            throw new InsufficientAuthenticationException("Account is not active.");
        }

        if (user.getRole() == com.gullygroom.user.UserRole.ADMIN
                && allowlistRepository.findByEmailIgnoreCaseAndActiveTrue(user.getEmail()).isEmpty()) {
            sessionRepository.revokeAllForUser(user.getId(), "ADMIN_NOT_ALLOWLISTED", now);
            throw new InsufficientAuthenticationException("Administrator access denied.");
        }

        UUID replacementId = UUID.randomUUID();
        String newRawRefresh = tokenCryptoService.generateOpaqueToken();
        String newTokenHash = tokenCryptoService.sha256Hex(newRawRefresh);

        // Enforce absolute session family lifetime by capping at the original session's expiresAt
        RefreshSession replacement = new RefreshSession(
                replacementId,
                user.getId(),
                existing.getTokenFamilyId(),
                newTokenHash,
                extractDeviceLabel(request),
                ipResolver.resolveClientIp(request),
                existing.getExpiresAt(),
                now);
        if (existing.isMfaVerified()) {
            replacement.markMfaVerified(existing.getMfaVerifiedAt());
        }

        existing.markRotated(replacementId, now);
        sessionRepository.save(existing);
        sessionRepository.save(replacement);

        String accessToken = jwtTokenService.issueAccessToken(
                user, replacement.getId(), replacement.isMfaVerified(), replacement.getMfaVerifiedAt());
        return new IssuedTokens(
                accessToken,
                user.getRole() == com.gullygroom.user.UserRole.ADMIN
                        ? Math.min(jwtTokenService.accessTokenTtlSeconds(), 900L)
                        : jwtTokenService.accessTokenTtlSeconds(),
                newRawRefresh, replacement);
    }

    @Transactional
    public void revokeByRawToken(String rawRefreshToken, String reason) {
        if (!StringUtils.hasText(rawRefreshToken)) {
            return;
        }
        String tokenHash = tokenCryptoService.sha256Hex(rawRefreshToken);
        sessionRepository.findByTokenHashForUpdate(tokenHash).ifPresent(session -> {
            session.revoke(reason, clock.instant());
            sessionRepository.save(session);
        });
    }

    @Transactional
    public int revokeAllForUser(Long userId, String reason) {
        return sessionRepository.revokeAllForUser(userId, reason, clock.instant());
    }

    @Transactional(readOnly = true)
    public List<RefreshSession> listActiveSessions(Long userId) {
        return sessionRepository.findByUserIdAndRevokedAtIsNullAndExpiresAtAfterOrderByCreatedAtDesc(
                userId, clock.instant());
    }

    @Transactional
    public void revokeSessionForUser(Long userId, UUID sessionId) {
        RefreshSession session = sessionRepository.findByIdAndUserId(sessionId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Session not found."));
        session.revoke("USER_REVOKED", clock.instant());
        sessionRepository.save(session);
    }

    private static String extractDeviceLabel(HttpServletRequest request) {
        if (request == null) {
            return "unknown";
        }
        String ua = request.getHeader("User-Agent");
        if (!StringUtils.hasText(ua)) {
            return "unknown";
        }
        return ua.length() > 200 ? ua.substring(0, 200) : ua;
    }
}
