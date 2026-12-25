package com.gullygroom.auth.mfa;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "admin_mfa_credentials")
@Getter
@Setter
@NoArgsConstructor
public class AdminMfaCredential {

    @Id
    @Column(name = "user_id")
    private Long userId;

    @Column(name = "encrypted_secret", nullable = false)
    private String encryptedSecret;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    @Column(name = "enrolled_at")
    private Instant enrolledAt;

    @Column(name = "last_used_step", nullable = false)
    private long lastUsedStep = -1L;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();
}
