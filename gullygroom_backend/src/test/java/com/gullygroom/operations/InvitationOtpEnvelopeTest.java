package com.gullygroom.operations;

import static org.assertj.core.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class InvitationOtpEnvelopeTest {
    private static InvitationOtpEnvelope envelope(byte fill) {
        byte[] key=new byte[32];
        Arrays.fill(key,fill);
        return new InvitationOtpEnvelope(Base64.getEncoder().encodeToString(key));
    }

    @Test void encryptsAndDecryptsWithoutPlaintextPayload() {
        var e=envelope((byte)1);
        UUID job=UUID.randomUUID(), invitation=UUID.randomUUID();
        var sealed=e.seal(job,invitation,1,"INVITE","Staff@Example.org","000042");
        assertThat(sealed.nonce()).hasSize(12);
        assertThat(new String(sealed.ciphertext(),StandardCharsets.ISO_8859_1)).doesNotContain("000042");
        assertThat(e.open(job,invitation,1,"INVITE","staff@example.org",
            sealed.nonce(),sealed.ciphertext(),sealed.keyVersion())).isEqualTo("000042");
    }

    @Test void tamperingAndContextChangesAreRejected() {
        var e=envelope((byte)2);
        UUID job=UUID.randomUUID(), invitation=UUID.randomUUID();
        var sealed=e.seal(job,invitation,1,"RESEND","staff@example.org","123456");
        byte[] tampered=sealed.ciphertext().clone();
        tampered[0]^=1;
        assertThatThrownBy(() -> e.open(job,invitation,1,"RESEND","staff@example.org",
            sealed.nonce(),tampered,1)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> e.open(UUID.randomUUID(),invitation,1,"RESEND","staff@example.org",
            sealed.nonce(),sealed.ciphertext(),1)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> e.open(job,invitation,2,"RESEND","staff@example.org",
            sealed.nonce(),sealed.ciphertext(),1)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> e.open(job,invitation,1,"INVITE","staff@example.org",
            sealed.nonce(),sealed.ciphertext(),1)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> e.open(job,invitation,1,"RESEND","other@example.org",
            sealed.nonce(),sealed.ciphertext(),1)).isInstanceOf(IllegalStateException.class);
    }

    @Test void wrongKeyAndVersionAreRejected() {
        var e=envelope((byte)3);
        UUID job=UUID.randomUUID(), invitation=UUID.randomUUID();
        var sealed=e.seal(job,invitation,1,"INVITE","staff@example.org","000001");
        assertThatThrownBy(() -> envelope((byte)4).open(job,invitation,1,"INVITE",
            "staff@example.org",sealed.nonce(),sealed.ciphertext(),1))
            .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> e.open(job,invitation,1,"INVITE","staff@example.org",
            sealed.nonce(),sealed.ciphertext(),2)).isInstanceOf(IllegalStateException.class);
    }

    @Test void missingAndInvalidKeyFailClosed() {
        assertThatThrownBy(() -> new InvitationOtpEnvelope(""))
            .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new InvitationOtpEnvelope("invalid"))
            .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new InvitationOtpEnvelope(Base64.getEncoder().encodeToString(new byte[16])))
            .isInstanceOf(IllegalStateException.class);
    }
}
