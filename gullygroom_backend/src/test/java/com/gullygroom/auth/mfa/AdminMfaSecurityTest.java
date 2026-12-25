package com.gullygroom.auth.mfa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class AdminMfaSecurityTest {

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
}
