package com.gullygroom.shop;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/**
 * Shop-level booking, cancellation, and payment acceptance policy configuration.
 */
@Getter
@Entity
@Table(name = "shop_policies")
@EntityListeners(AuditingEntityListener.class)
public class ShopPolicy {

    @Id
    @Column(name = "shop_id")
    private Long shopId;

    @Column(name = "min_advance_minutes", nullable = false)
    private int minAdvanceMinutes = 30;

    @Column(name = "max_advance_days", nullable = false)
    private int maxAdvanceDays = 30;

    @Column(name = "free_cancellation_hours", nullable = false)
    private int freeCancellationHours = 24;

    @Column(name = "cleanup_buffer_minutes", nullable = false)
    private int cleanupBufferMinutes = 5;

    @Column(name = "late_grace_minutes", nullable = false)
    private int lateGraceMinutes = 10;

    @Column(name = "walk_ins_accepted", nullable = false)
    private boolean walkInsAccepted = true;

    @Column(name = "online_payment_accepted", nullable = false)
    private boolean onlinePaymentAccepted = false;

    @Column(name = "pay_at_salon_accepted", nullable = false)
    private boolean payAtSalonAccepted = true;

    @Column(name = "group_booking_accepted", nullable = false)
    private boolean groupBookingAccepted = false;

    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ShopPolicy() {
        // Required by JPA
    }

    public ShopPolicy(Long shopId) {
        this.shopId = shopId;
    }

    public void update(
            int minAdvanceMinutes,
            int maxAdvanceDays,
            int freeCancellationHours,
            int cleanupBufferMinutes,
            int lateGraceMinutes,
            boolean walkInsAccepted,
            boolean onlinePaymentAccepted,
            boolean payAtSalonAccepted,
            boolean groupBookingAccepted
    ) {
        this.minAdvanceMinutes = minAdvanceMinutes;
        this.maxAdvanceDays = maxAdvanceDays;
        this.freeCancellationHours = freeCancellationHours;
        this.cleanupBufferMinutes = cleanupBufferMinutes;
        this.lateGraceMinutes = lateGraceMinutes;
        this.walkInsAccepted = walkInsAccepted;
        this.onlinePaymentAccepted = onlinePaymentAccepted;
        this.payAtSalonAccepted = payAtSalonAccepted;
        this.groupBookingAccepted = groupBookingAccepted;
    }
}
