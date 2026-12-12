package com.gullygroom.auth;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;

/**
 * Purpose-bound, hashed OTP verification challenge stored in {@code verification_challenges}.
 */
@Getter
@Entity
@Table(name = "verification_challenges")
public class VerificationChallenge {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "purpose", nullable = false, length = 32)
    private ChallengePurpose purpose;

    @Column(name = "target_identifier", nullable = false, length = 255)
    private String targetIdentifier;

    @Column(name = "otp_hmac_hash", nullable = false, length = 128)
    private String otpHmacHash;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "max_attempts", nullable = false)
    private int maxAttempts;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "consumed_at")
    private Instant consumedAt;

    @Column(name = "invalidated_at")
    private Instant invalidatedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected VerificationChallenge() {
        // Required by JPA
    }

    public VerificationChallenge(
            UUID id,
            Long userId,
            ChallengePurpose purpose,
            String targetIdentifier,
            String otpHmacHash,
            int maxAttempts,
            Instant expiresAt,
            Instant createdAt
    ) {
        this.id = id;
        this.userId = userId;
        this.purpose = purpose;
        this.targetIdentifier = targetIdentifier;
        this.otpHmacHash = otpHmacHash;
        this.attemptCount = 0;
        this.maxAttempts = maxAttempts;
        this.expiresAt = expiresAt;
        this.createdAt = createdAt;
    }

    public boolean isExpired(Instant now) {
        return !now.isBefore(expiresAt);
    }

    public boolean isAttemptsExhausted() {
        return attemptCount >= maxAttempts;
    }

    public boolean isActive(Instant now) {
        return consumedAt == null && invalidatedAt == null && !isExpired(now) && !isAttemptsExhausted();
    }

    public void incrementAttempts(Instant now) {
        this.attemptCount += 1;
        if (this.attemptCount >= this.maxAttempts && this.invalidatedAt == null) {
            this.invalidatedAt = now;
        }
    }

    public void markConsumed(Instant now) {
        this.consumedAt = now;
    }
}
