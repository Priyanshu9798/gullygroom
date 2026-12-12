package com.gullygroom.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import lombok.Getter;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/**
 * Core authentication and account identity stored in {@code users}.
 */
@Getter
@Entity
@Table(name = "users")
@EntityListeners(AuditingEntityListener.class)
public class UserAccount {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "email", nullable = false, unique = true, length = 255)
    private String email;

    @Column(name = "mobile_e164", unique = true, length = 20)
    private String mobileE164;

    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 20)
    private UserRole role;

    @Enumerated(EnumType.STRING)
    @Column(name = "account_status", nullable = false, length = 30)
    private AccountStatus accountStatus;

    @Column(name = "email_verified", nullable = false)
    private boolean emailVerified;

    @Column(name = "email_verified_at")
    private Instant emailVerifiedAt;

    @Column(name = "mobile_verified", nullable = false)
    private boolean mobileVerified;

    @Column(name = "mobile_verified_at")
    private Instant mobileVerifiedAt;

    @Column(name = "password_changed_at", nullable = false)
    private Instant passwordChangedAt;

    @Column(name = "last_login_at")
    private Instant lastLoginAt;

    @Column(name = "terms_accepted_at")
    private Instant termsAcceptedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected UserAccount() {
        // Required by JPA
    }

    public UserAccount(
            String email,
            String mobileE164,
            String passwordHash,
            UserRole role,
            AccountStatus accountStatus,
            boolean emailVerified,
            Instant emailVerifiedAt,
            Instant passwordChangedAt,
            Instant termsAcceptedAt
    ) {
        this.email = email;
        this.mobileE164 = mobileE164;
        this.passwordHash = passwordHash;
        this.role = role;
        this.accountStatus = accountStatus;
        this.emailVerified = emailVerified;
        this.emailVerifiedAt = emailVerifiedAt;
        this.mobileVerified = false;
        this.passwordChangedAt = passwordChangedAt;
        this.termsAcceptedAt = termsAcceptedAt;
    }

    /**
     * Marks email as verified. Only transitions {@link AccountStatus#PENDING_VERIFICATION}
     * to {@link AccountStatus#ACTIVE}; never reactivates suspended, banned, or deleted accounts.
     */
    public void markEmailVerified(Instant now) {
        this.emailVerified = true;
        if (this.emailVerifiedAt == null) {
            this.emailVerifiedAt = now;
        }
        if (this.accountStatus == AccountStatus.PENDING_VERIFICATION) {
            this.accountStatus = AccountStatus.ACTIVE;
        }
    }

    public void stageUnverifiedMobile(String normalizedE164) {
        this.mobileE164 = normalizedE164;
        this.mobileVerified = false;
        this.mobileVerifiedAt = null;
    }

    public void markMobileVerified(String normalizedE164, Instant now) {
        this.mobileE164 = normalizedE164;
        this.mobileVerified = true;
        this.mobileVerifiedAt = now;
    }

    public void changePassword(String newPasswordHash, Instant now) {
        this.passwordHash = newPasswordHash;
        this.passwordChangedAt = now;
    }

    public void recordLogin(Instant now) {
        this.lastLoginAt = now;
    }

    public void setAccountStatus(AccountStatus accountStatus) {
        this.accountStatus = accountStatus;
    }

    public boolean isEligibleForAuthentication() {
        return this.emailVerified && this.accountStatus == AccountStatus.ACTIVE;
    }
}
