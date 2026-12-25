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

    public JwtUserStatusConverter(UserAccountRepository userAccountRepository) {
        this.userAccountRepository = userAccountRepository;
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
