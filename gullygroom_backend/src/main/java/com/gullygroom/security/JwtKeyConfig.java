package com.gullygroom.security;

import com.gullygroom.config.AuthProperties;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.proc.SecurityContext;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.util.StringUtils;

/**
 * Configures RSA-256 {@link JwtEncoder} and {@link JwtDecoder} beans with strict issuer,
 * audience, timestamp, and algorithm validation.
 */
@Configuration
public class JwtKeyConfig {

    @Bean
    public KeyPair jwtRsaKeyPair(AuthProperties authProperties) {
        String privPem = authProperties.jwt().privateKeyPem();
        String pubPem = authProperties.jwt().publicKeyPem();

        if (StringUtils.hasText(privPem) && StringUtils.hasText(pubPem)) {
            return new KeyPair(parsePublicKey(pubPem), parsePrivateKey(privPem));
        }

        // Ephemeral RSA-2048 keypair for dev/test only (prod validator rejects missing PEMs)
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (Exception e) {
            throw new IllegalStateException("Failed to generate development RSA key pair", e);
        }
    }

    @Bean
    public JwtEncoder jwtEncoder(KeyPair jwtRsaKeyPair) {
        RSAKey rsaKey = new RSAKey.Builder((RSAPublicKey) jwtRsaKeyPair.getPublic())
                .privateKey((RSAPrivateKey) jwtRsaKeyPair.getPrivate())
                .keyID("gullygroom-rsa-1")
                .build();
        return new NimbusJwtEncoder(new ImmutableJWKSet<SecurityContext>(new JWKSet(rsaKey)));
    }

    @Bean
    public JwtDecoder jwtDecoder(KeyPair jwtRsaKeyPair, AuthProperties authProperties) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder
                .withPublicKey((RSAPublicKey) jwtRsaKeyPair.getPublic())
                .signatureAlgorithm(SignatureAlgorithm.RS256)
                .build();

        OAuth2TokenValidator<Jwt> audienceValidator = jwt -> {
            List<String> audiences = jwt.getAudience();
            if (audiences != null && audiences.contains(authProperties.jwt().audience())) {
                return OAuth2TokenValidatorResult.success();
            }
            return OAuth2TokenValidatorResult.failure(
                    new OAuth2Error("invalid_token", "Required audience is missing.", null));
        };

        OAuth2TokenValidator<Jwt> validator = new DelegatingOAuth2TokenValidator<>(
                new JwtTimestampValidator(),
                new JwtIssuerValidator(authProperties.jwt().issuer()),
                audienceValidator);

        decoder.setJwtValidator(validator);
        return decoder;
    }

    private static RSAPublicKey parsePublicKey(String pem) {
        try {
            String normalized = normalizePem(pem, "PUBLIC KEY");
            byte[] decoded = Base64.getDecoder().decode(normalized);
            return (RSAPublicKey) KeyFactory.getInstance("RSA")
                    .generatePublic(new X509EncodedKeySpec(decoded));
        } catch (Exception e) {
            throw new IllegalStateException("Invalid JWT_PUBLIC_KEY_PEM", e);
        }
    }

    private static RSAPrivateKey parsePrivateKey(String pem) {
        try {
            String normalized = normalizePem(pem, "PRIVATE KEY");
            byte[] decoded = Base64.getDecoder().decode(normalized);
            return (RSAPrivateKey) KeyFactory.getInstance("RSA")
                    .generatePrivate(new PKCS8EncodedKeySpec(decoded));
        } catch (Exception e) {
            throw new IllegalStateException("Invalid JWT_PRIVATE_KEY_PEM", e);
        }
    }

    private static String normalizePem(String pem, String label) {
        return pem.replace("\\n", "\n")
                .replace("-----BEGIN " + label + "-----", "")
                .replace("-----END " + label + "-----", "")
                .replaceAll("\\s+", "");
    }
}
