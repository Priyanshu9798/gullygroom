package com.gullygroom.security;

import com.gullygroom.auth.ChallengePurpose;
import com.gullygroom.config.AuthProperties;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Service;

/**
 * Cryptographic primitives for opaque refresh/reset tokens and keyed HMAC OTP hashing.
 */
@Service
public class TokenCryptoService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final HexFormat HEX = HexFormat.of();

    private final byte[] otpHmacKeyBytes;

    public TokenCryptoService(AuthProperties authProperties) {
        String secret = authProperties.otp().hmacSecret();
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("app.auth.otp.hmac-secret must be configured.");
        }
        this.otpHmacKeyBytes = secret.getBytes(StandardCharsets.UTF_8);
    }

    public String generateOpaqueToken() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public String generateNumericOtp(int digits) {
        int bound = (int) Math.pow(10, digits);
        int code = SECURE_RANDOM.nextInt(bound);
        return String.format("%0" + digits + "d", code);
    }

    public String sha256Hex(String rawValue) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(rawValue.getBytes(StandardCharsets.UTF_8));
            return HEX.formatHex(hashed);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", e);
        }
    }

    public String hmacOtp(UUID challengeId, ChallengePurpose purpose, String otp) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(otpHmacKeyBytes, "HmacSHA256"));
            String payload = challengeId + ":" + purpose.name() + ":" + otp;
            byte[] signature = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            return HEX.formatHex(signature);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Failed to compute OTP HMAC", e);
        }
    }

    /** Key-separated verifier for a single generation of a staff membership invitation. */
    public String hmacStaffInvitationOtp(UUID invitationId, long generation, long shopId,
            String recipientEmail, String otp) {
        if (invitationId == null || generation < 1 || shopId < 1 || recipientEmail == null ||
            otp == null || !otp.matches("[0-9]{6}"))
            throw new IllegalArgumentException("Invalid invitation OTP context");
        try {
            Mac derivation = Mac.getInstance("HmacSHA256");
            derivation.init(new SecretKeySpec(otpHmacKeyBytes, "HmacSHA256"));
            byte[] purposeKey = derivation.doFinal("GullyGroom/staff-invitation-otp/v1"
                .getBytes(StandardCharsets.UTF_8));
            String canonicalEmail = recipientEmail.strip().toLowerCase(java.util.Locale.ROOT);
            String payload = invitationId + "\n" + generation + "\n" + shopId + "\n" +
                canonicalEmail.getBytes(StandardCharsets.UTF_8).length + ":" + canonicalEmail + "\n" + otp;
            Mac verifier = Mac.getInstance("HmacSHA256");
            verifier.init(new SecretKeySpec(purposeKey, "HmacSHA256"));
            return HEX.formatHex(verifier.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Failed to compute invitation OTP verifier", e);
        }
    }

    public boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null) {
            return false;
        }
        return MessageDigest.isEqual(
                a.getBytes(StandardCharsets.UTF_8),
                b.getBytes(StandardCharsets.UTF_8));
    }
}
