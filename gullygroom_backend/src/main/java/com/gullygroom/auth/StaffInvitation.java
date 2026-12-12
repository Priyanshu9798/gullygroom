package com.gullygroom.auth;

import com.gullygroom.user.UserRole;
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
 * Secure staff invitation foundation stored in {@code staff_invitations}.
 */
@Getter
@Entity
@Table(name = "staff_invitations")
public class StaffInvitation {

    @Id
    private UUID id;

    @Column(name = "email", nullable = false, length = 255)
    private String email;

    @Column(name = "invited_by_user_id", nullable = false)
    private Long invitedByUserId;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 20)
    private UserRole role;

    @Column(name = "shop_id")
    private Long shopId;

    @Column(name = "token_hash", nullable = false, unique = true, length = 128)
    private String tokenHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private StaffInvitationStatus status;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "accepted_user_id")
    private Long acceptedUserId;

    @Column(name = "accepted_at")
    private Instant acceptedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected StaffInvitation() {
        // Required by JPA
    }

    public StaffInvitation(
            UUID id,
            String email,
            Long invitedByUserId,
            Long shopId,
            String tokenHash,
            Instant expiresAt,
            Instant createdAt
    ) {
        this.id = id;
        this.email = email;
        this.invitedByUserId = invitedByUserId;
        this.role = UserRole.STAFF;
        this.shopId = shopId;
        this.tokenHash = tokenHash;
        this.status = StaffInvitationStatus.PENDING;
        this.expiresAt = expiresAt;
        this.createdAt = createdAt;
    }

    public boolean isRedeemable(Instant now) {
        return status == StaffInvitationStatus.PENDING
                && role == UserRole.STAFF
                && now.isBefore(expiresAt);
    }

    public void markAccepted(Long userId, Instant now) {
        this.status = StaffInvitationStatus.ACCEPTED;
        this.acceptedUserId = userId;
        this.acceptedAt = now;
    }
}
