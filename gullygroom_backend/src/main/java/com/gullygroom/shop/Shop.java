package com.gullygroom.shop;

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
import java.util.UUID;
import lombok.Getter;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/**
 * Core salon/barber shop location entity stored in {@code shops}.
 */
@Getter
@Entity
@Table(name = "shops")
@EntityListeners(AuditingEntityListener.class)
public class Shop {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "public_id", nullable = false, unique = true)
    private UUID publicId;

    @Column(name = "owner_user_id", nullable = false)
    private Long ownerUserId;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "slug", nullable = false, unique = true, length = 140)
    private String slug;

    @Column(name = "description", length = 2000)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "shop_type", nullable = false, length = 20)
    private ShopType shopType;

    @Column(name = "contact_email", length = 255)
    private String contactEmail;

    @Column(name = "contact_mobile", length = 20)
    private String contactMobile;

    @Column(name = "website_url", length = 255)
    private String websiteUrl;

    @Column(name = "business_reg_number", length = 100)
    private String businessRegNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private ShopStatus status;

    @Column(name = "latest_rejection_reason", length = 500)
    private String latestRejectionReason;

    @Column(name = "verified_at")
    private Instant verifiedAt;

    @Column(name = "verified_by_user_id")
    private Long verifiedByUserId;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Column(name = "booking_revision", insertable = false, updatable = false)
    private long bookingRevision = 0;
    @Column(name = "notice_minutes", insertable = false, updatable = false)
    private int noticeMinutes = 20;
    @Column(name = "advance_days", insertable = false, updatable = false)
    private int advanceDays = 14;
    @Column(name = "slot_minutes", insertable = false, updatable = false)
    private int slotMinutes = 15;
    @Column(name = "grace_minutes", insertable = false, updatable = false)
    private int graceMinutes = 10;
    @Column(name = "cleanup_floor", insertable = false, updatable = false)
    private int cleanupFloor = 0;
    @Column(name = "allow_walk", insertable = false, updatable = false)
    private boolean allowWalk = true;
    @Column(name = "allow_group", insertable = false, updatable = false)
    private boolean allowGroup = true;


    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Shop() {
        // Required by JPA
    }

    public Shop(
            UUID publicId,
            Long ownerUserId,
            String name,
            String slug,
            String description,
            ShopType shopType,
            String contactEmail,
            String contactMobile,
            String websiteUrl,
            String businessRegNumber
    ) {
        this.publicId = publicId;
        this.ownerUserId = ownerUserId;
        this.name = name;
        this.slug = slug;
        this.description = description;
        this.shopType = shopType;
        this.contactEmail = contactEmail;
        this.contactMobile = contactMobile;
        this.websiteUrl = websiteUrl;
        this.businessRegNumber = businessRegNumber;
        this.status = ShopStatus.DRAFT;
    }

    public void updateProfile(
            String name,
            String description,
            ShopType shopType,
            String contactEmail,
            String contactMobile,
            String websiteUrl,
            String businessRegNumber
    ) {
        if (name != null) this.name = name.trim();
        if (description != null) this.description = description.trim();
        if (shopType != null) this.shopType = shopType;
        if (contactEmail != null) this.contactEmail = contactEmail.trim();
        if (contactMobile != null) this.contactMobile = contactMobile.trim();
        if (websiteUrl != null) this.websiteUrl = websiteUrl.trim();
        if (businessRegNumber != null) this.businessRegNumber = businessRegNumber.trim();
    }

    public void transitionTo(ShopStatus nextStatus) {
        this.status = nextStatus;
    }

    public void markApproved(Long adminUserId, Instant now) {
        this.status = ShopStatus.ACTIVE;
        this.verifiedAt = now;
        this.verifiedByUserId = adminUserId;
        this.latestRejectionReason = null;
    }

    public void markRejected(String reason) {
        this.status = ShopStatus.REJECTED;
        this.latestRejectionReason = reason;
    }
}
