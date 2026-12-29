package com.gullygroom.operations;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Purpose-specific temporary OTP envelope. No production key fallback. */
@Component
class InvitationOtpEnvelope {
    static final int KEY_VERSION=1;
    private static final SecureRandom RANDOM=new SecureRandom();
    private final byte[] key;

    InvitationOtpEnvelope(@Value("${STAFF_INVITATION_ENCRYPTION_KEY_BASE64:}") String encoded) {
        try { key=Base64.getDecoder().decode(encoded); }
        catch (IllegalArgumentException invalid) { throw new IllegalStateException("Invitation email key is invalid",invalid); }
        if (key.length!=32) throw new IllegalStateException("Invitation email AES-256 key is required");
    }

    record Sealed(byte[] nonce,byte[] ciphertext,int keyVersion) {}

    Sealed seal(UUID job,UUID invitation,long generation,String event,String email,String otp) {
        if (otp==null || !otp.matches("[0-9]{6}")) throw new IllegalArgumentException("Invalid OTP format");
        byte[] nonce=new byte[12];
        RANDOM.nextBytes(nonce);
        try {
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,nonce));
            cipher.updateAAD(aad(job,invitation,generation,event,email,KEY_VERSION));
            return new Sealed(nonce,cipher.doFinal(otp.getBytes(StandardCharsets.US_ASCII)),KEY_VERSION);
        } catch (GeneralSecurityException failed) { throw new IllegalStateException("Invitation OTP encryption failed",failed); }
    }

    String open(UUID job,UUID invitation,long generation,String event,String email,
            byte[] nonce,byte[] ciphertext,int keyVersion) {
        if (keyVersion!=KEY_VERSION || nonce==null || nonce.length!=12 || ciphertext==null)
            throw new IllegalStateException("Invitation OTP key or payload unavailable");
        try {
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,nonce));
            cipher.updateAAD(aad(job,invitation,generation,event,email,keyVersion));
            String otp=new String(cipher.doFinal(ciphertext),StandardCharsets.US_ASCII);
            if (!otp.matches("[0-9]{6}")) throw new IllegalStateException("Invitation OTP payload invalid");
            return otp;
        } catch (GeneralSecurityException failed) { throw new IllegalStateException("Invitation OTP authentication failed",failed); }
    }

    private byte[] aad(UUID job,UUID invitation,long generation,String event,String email,int version) {
        if (job==null || invitation==null || generation<1 || event==null || email==null)
            throw new IllegalArgumentException("Invalid invitation delivery context");
        byte[] eventBytes=event.getBytes(StandardCharsets.US_ASCII);
        byte[] emailBytes=email.strip().toLowerCase(java.util.Locale.ROOT).getBytes(StandardCharsets.UTF_8);
        return ByteBuffer.allocate(4+16+16+8+4+eventBytes.length+4+emailBytes.length)
            .putInt(version).putLong(job.getMostSignificantBits()).putLong(job.getLeastSignificantBits())
            .putLong(invitation.getMostSignificantBits()).putLong(invitation.getLeastSignificantBits())
            .putLong(generation).putInt(eventBytes.length).put(eventBytes)
            .putInt(emailBytes.length).put(emailBytes).array();
    }
}
