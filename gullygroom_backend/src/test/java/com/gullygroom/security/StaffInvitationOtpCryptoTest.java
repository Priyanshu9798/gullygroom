package com.gullygroom.security;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.gullygroom.config.AuthProperties;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class StaffInvitationOtpCryptoTest {
    @Test
    void sixDigitGeneratorPreservesTheFullNumericFormat() {
        var auth=mock(AuthProperties.class);
        var otp=mock(AuthProperties.Otp.class);
        when(auth.otp()).thenReturn(otp);
        when(otp.hmacSecret()).thenReturn("synthetic-test-only-invitation-hmac-key");
        var crypto=new TokenCryptoService(auth);
        for (int i=0;i<1000;i++) assertThat(crypto.generateNumericOtp(6)).matches("[0-9]{6}");
        assertThat(crypto.hmacStaffInvitationOtp(UUID.randomUUID(),1,1,"a@example.invalid","000001"))
            .matches("[0-9a-f]{64}");
    }

    @Test
    void verifierBindsInvitationGenerationSalonAndRecipient() {
        var auth=mock(AuthProperties.class);
        var otp=mock(AuthProperties.Otp.class);
        when(auth.otp()).thenReturn(otp);
        when(otp.hmacSecret()).thenReturn("synthetic-test-only-invitation-hmac-key");
        var crypto=new TokenCryptoService(auth);
        UUID id=UUID.randomUUID();
        String expected=crypto.hmacStaffInvitationOtp(id,1,9,"staff@example.invalid","000042");
        assertThat(expected).isEqualTo(crypto.hmacStaffInvitationOtp(id,1,9,"STAFF@example.invalid","000042"));
        assertThat(expected).isNotEqualTo(crypto.hmacStaffInvitationOtp(UUID.randomUUID(),1,9,"staff@example.invalid","000042"));
        assertThat(expected).isNotEqualTo(crypto.hmacStaffInvitationOtp(id,2,9,"staff@example.invalid","000042"));
        assertThat(expected).isNotEqualTo(crypto.hmacStaffInvitationOtp(id,1,10,"staff@example.invalid","000042"));
        assertThat(expected).isNotEqualTo(crypto.hmacStaffInvitationOtp(id,1,9,"other@example.invalid","000042"));
        assertThatThrownBy(() -> crypto.hmacStaffInvitationOtp(id,1,9,"staff@example.invalid","42"))
            .isInstanceOf(IllegalArgumentException.class);
    }
}
