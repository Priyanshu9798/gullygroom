package com.gullygroom.shop;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;

/**
 * Immutable audit record of salon lifecycle transitions.
 */
@Getter
@Entity
@Table(name = "shop_status_history")
public class ShopStatusHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "shop_id", nullable = false)
    private Long shopId;

    @Column(name = "actor_user_id", nullable = false)
    private Long actorUserId;

    @Enumerated(EnumType.STRING)
    @Column(name = "previous_status", length = 20)
    private ShopStatus previousStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "new_status", nullable = false, length = 20)
    private ShopStatus newStatus;

    @Column(name = "reason", length = 500)
    private String reason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ShopStatusHistory() {
        // Required by JPA
    }

    public ShopStatusHistory(
            Long shopId,
            Long actorUserId,
            ShopStatus previousStatus,
            ShopStatus newStatus,
            String reason,
            Instant createdAt
    ) {
        this.shopId = shopId;
        this.actorUserId = actorUserId;
        this.previousStatus = previousStatus;
        this.newStatus = newStatus;
        this.reason = reason;
        this.createdAt = createdAt;
    }
}
