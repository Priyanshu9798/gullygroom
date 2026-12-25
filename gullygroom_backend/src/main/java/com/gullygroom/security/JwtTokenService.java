package com.gullygroom.security;

import com.gullygroom.config.AuthProperties;
import com.gullygroom.user.UserAccount;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

/**
 * Issues short-lived RS256 JWT access tokens containing only minimal authorization claims.
 */
@Service
public class JwtTokenService {

    public static final String CLAIM_ROLE = "role";
    public static final String CLAIM_PWD_AT = "pwd_at";
    public static final String CLAIM_MFA_VERIFIED = "mfa_verified";
    public static final String CLAIM_MFA_AUTH_TIME = "mfa_auth_time";
    private static final long ADMIN_MAX_ACCESS_TTL_SECONDS = 900L;

    private final JwtEncoder jwtEncoder;
    private final AuthProperties authProperties;
    private final Clock clock;

    public JwtTokenService(JwtEncoder jwtEncoder, AuthProperties authProperties, Clock clock) {
        this.jwtEncoder = jwtEncoder;
        this.authProperties = authProperties;
        this.clock = clock;
    }

    public String issueAccessToken(UserAccount user) {
        return issueAccessToken(user, null);
    }

    public String issueAccessToken(UserAccount user, java.util.UUID sessionId) {
        return issueAccessToken(user, sessionId, false, null);
    }

    public String issueAccessToken(
            UserAccount user,
            java.util.UUID sessionId,
            boolean mfaVerified,
            Instant mfaAuthTime
    ) {
        Instant now = clock.instant();
        long ttlSeconds = user.getRole() == com.gullygroom.user.UserRole.ADMIN
                ? Math.min(authProperties.jwt().accessTtlSeconds(), ADMIN_MAX_ACCESS_TTL_SECONDS)
                : authProperties.jwt().accessTtlSeconds();
        Instant expiresAt = now.plusSeconds(ttlSeconds);

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(authProperties.jwt().issuer())
                .audience(List.of(authProperties.jwt().audience()))
                .subject(String.valueOf(user.getId()))
                .issuedAt(now)
                .expiresAt(expiresAt)
                .id(UUID.randomUUID().toString())
                .claims(values -> {
                    if (sessionId != null) {
                        values.put("sid", sessionId.toString());
                    }
                    if (user.getRole() == com.gullygroom.user.UserRole.ADMIN) {
                        values.put(CLAIM_MFA_VERIFIED, mfaVerified);
                        if (mfaAuthTime != null) {
                            values.put(CLAIM_MFA_AUTH_TIME, mfaAuthTime.toEpochMilli());
                        }
                    }
                })
                .claim(CLAIM_ROLE, user.getRole().name())
                .claim(CLAIM_PWD_AT, user.getPasswordChangedAt().toEpochMilli())
                .build();

        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).build();
        return jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    public long accessTokenTtlSeconds() {
        return authProperties.jwt().accessTtlSeconds();
    }
}
