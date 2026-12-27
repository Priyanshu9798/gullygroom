package com.gullygroom.security;

import com.gullygroom.user.UserAccount;
import com.gullygroom.user.UserAccountRepository;
import java.util.List;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

/**
 * Converts a validated JWT into an authenticated principal while enforcing live database
 * account status and password-change revocation checks.
 */
@Component
public class JwtUserStatusConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    private final UserAccountRepository userAccountRepository;
    private final com.gullygroom.auth.RefreshSessionRepository sessionRepository;
    private final com.gullygroom.auth.mfa.AdminAllowlistRepository allowlistRepository;
    private final java.time.Clock clock;

    public JwtUserStatusConverter(
            UserAccountRepository userAccountRepository,
            com.gullygroom.auth.RefreshSessionRepository sessionRepository,
            com.gullygroom.auth.mfa.AdminAllowlistRepository allowlistRepository,
            java.time.Clock clock) {
        this.userAccountRepository = userAccountRepository;
        this.sessionRepository = sessionRepository;
        this.allowlistRepository = allowlistRepository;
        this.clock = clock;
    }

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        Long userId;
        try {
            userId = Long.parseLong(jwt.getSubject());
        } catch (NumberFormatException ex) {
            throw new InsufficientAuthenticationException("Invalid token subject.");
        }

        UserAccount user = userAccountRepository.findById(userId)
                .orElseThrow(() -> new InsufficientAuthenticationException("Account no longer exists."));

        if (!user.isEligibleForAuthentication()) {
            throw new InsufficientAuthenticationException("Account is not active.");
        }

        Number pwdAtClaim = jwt.getClaim(JwtTokenService.CLAIM_PWD_AT);
        if (pwdAtClaim == null || pwdAtClaim.longValue() < user.getPasswordChangedAt().toEpochMilli()) {
            throw new InsufficientAuthenticationException("Token invalidated by password change.");
        }

        String roleClaim = jwt.getClaimAsString(JwtTokenService.CLAIM_ROLE);
        if (roleClaim == null || !roleClaim.equals(user.getRole().name())) {
            throw new InsufficientAuthenticationException("Token role mismatch.");
        }

        if (user.getRole() == com.gullygroom.user.UserRole.ADMIN) {
            if (allowlistRepository
                    .findByEmailIgnoreCaseAndActiveTrue(user.getEmail())
                    .isEmpty()) {
                throw new InsufficientAuthenticationException("Admin access is not allowed.");
            }

            java.util.UUID sessionId;
            try {
                sessionId = java.util.UUID.fromString(jwt.getClaimAsString("sid"));
            } catch (IllegalArgumentException | NullPointerException ex) {
                throw new InsufficientAuthenticationException("Invalid admin session.");
            }

            var session = sessionRepository.findByIdAndUserId(sessionId, userId)
                    .orElseThrow(() -> new InsufficientAuthenticationException("Admin session not found."));

            if (session.isRevoked() || session.isExpired(clock.instant())) {
                throw new InsufficientAuthenticationException("Admin session is no longer active.");
            }

            if (Boolean.TRUE.equals(jwt.getClaim(JwtTokenService.CLAIM_MFA_VERIFIED))
                    && !session.isMfaVerified()) {
                throw new InsufficientAuthenticationException("Admin MFA session mismatch.");
            }
        }

        String grantedRole = "ROLE_" + user.getRole().name();
        if (user.getRole() == com.gullygroom.user.UserRole.ADMIN
                && !Boolean.TRUE.equals(jwt.getClaim(JwtTokenService.CLAIM_MFA_VERIFIED))) {
            grantedRole = "ROLE_ADMIN_MFA_PENDING";
        }
        List<SimpleGrantedAuthority> authorities = List.of(
                new SimpleGrantedAuthority(grantedRole));
        return new JwtAuthenticationToken(jwt, authorities, String.valueOf(user.getId()));
    }
}
