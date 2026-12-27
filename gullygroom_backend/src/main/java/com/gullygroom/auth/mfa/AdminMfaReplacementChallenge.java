package com.gullygroom.auth.mfa;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "admin_mfa_replacement_challenges")
@Getter @Setter @NoArgsConstructor
public class AdminMfaReplacementChallenge {
    @Id private UUID id;
    @Column(name="user_id", nullable=false) private Long userId;
    @Column(name="session_id", nullable=false) private UUID sessionId;
    @Column(name="pending_encrypted_secret", nullable=false) private String pendingEncryptedSecret;
    @Column(name="recovery_code_hash") private String recoveryCodeHash;
    @Column(name="credential_version", nullable=false) private long credentialVersion;
    @Column(name="expires_at", nullable=false) private Instant expiresAt;
    @Column(nullable=false) private int attempts;
    @Column(name="consumed_at") private Instant consumedAt;
    @Column(name="created_at", nullable=false) private Instant createdAt;
}
