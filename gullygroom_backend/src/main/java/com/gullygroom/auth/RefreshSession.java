package com.gullygroom.auth;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;

/**
 * Opaque refresh session stored as a SHA-256 hash in {@code refresh_sessions}.
 */
@Getter
@Entity
@Table(name = "refresh_sessions")
public class RefreshSession {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "token_family_id", nullable = false)
    private UUID tokenFamilyId;

    @Column(name = "token_hash", nullable = false, unique = true, length = 128)
    private String tokenHash;

    @Column(name = "device_label", length = 200)
    private String deviceLabel;

    @Column(name = "ip_address", length = 64)
    private String ipAddress;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "last_used_at")
    private Instant lastUsedAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "revocation_reason", length = 64)
    private String revocationReason;

    @Column(name = "replaced_by_session_id")
    private UUID replacedBySessionId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "mfa_verified", nullable = false)
    private boolean mfaVerified;

    @Column(name = "mfa_verified_at")
    private Instant mfaVerifiedAt;

    protected RefreshSession() {
        // Required by JPA
    }

    public RefreshSession(
            UUID id,
            Long userId,
            UUID tokenFamilyId,
            String tokenHash,
            String deviceLabel,
            String ipAddress,
            Instant expiresAt,
            Instant createdAt
    ) {
        this.id = id;
        this.userId = userId;
        this.tokenFamilyId = tokenFamilyId;
        this.tokenHash = tokenHash;
        this.deviceLabel = deviceLabel;
        this.ipAddress = ipAddress;
        this.expiresAt = expiresAt;
        this.lastUsedAt = createdAt;
        this.createdAt = createdAt;
    }

    public boolean isRevoked() {
        return revokedAt != null;
    }

    public boolean isExpired(Instant now) {
        return !now.isBefore(expiresAt);
    }

    public void markMfaVerified(Instant now) {
        this.mfaVerified = true;
        this.mfaVerifiedAt = now;
    }

    public void markRotated(UUID replacementSessionId, Instant now) {
        this.lastUsedAt = now;
        this.revokedAt = now;
        this.revocationReason = "ROTATED";
        this.replacedBySessionId = replacementSessionId;
    }

    public void revoke(String reason, Instant now) {
        if (this.revokedAt == null) {
            this.revokedAt = now;
            this.revocationReason = reason;
        }
    }
}
