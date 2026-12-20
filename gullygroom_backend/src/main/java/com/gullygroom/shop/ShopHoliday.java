package com.gullygroom.shop;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.util.UUID;
import lombok.Getter;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/**
 * Date-specific or multi-day closure / special opening hours override for a {@link Shop}.
 */
@Getter
@Entity
@Table(name = "shop_holidays")
@EntityListeners(AuditingEntityListener.class)
public class ShopHoliday {

    @Id
    private UUID id;

    @Column(name = "shop_id", nullable = false)
    private Long shopId;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    @Column(name = "closed", nullable = false)
    private boolean closed;

    @Column(name = "special_open_time")
    @JdbcTypeCode(SqlTypes.LOCAL_TIME)
    private LocalTime specialOpenTime;

    @Column(name = "special_close_time")
    @JdbcTypeCode(SqlTypes.LOCAL_TIME)
    private LocalTime specialCloseTime;

    @Column(name = "reason", nullable = false, length = 300)
    private String reason;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ShopHoliday() {
        // Required by JPA
    }

    public ShopHoliday(
            UUID id,
            Long shopId,
            LocalDate startDate,
            LocalDate endDate,
            boolean closed,
            LocalTime specialOpenTime,
            LocalTime specialCloseTime,
            String reason
    ) {
        this.id = id;
        this.shopId = shopId;
        this.startDate = startDate;
        this.endDate = endDate;
        this.closed = closed;
        this.specialOpenTime = specialOpenTime;
        this.specialCloseTime = specialCloseTime;
        this.reason = reason.trim();
    }

    public void update(
            LocalDate startDate,
            LocalDate endDate,
            boolean closed,
            LocalTime specialOpenTime,
            LocalTime specialCloseTime,
            String reason
    ) {
        this.startDate = startDate;
        this.endDate = endDate;
        this.closed = closed;
        this.specialOpenTime = specialOpenTime;
        this.specialCloseTime = specialCloseTime;
        this.reason = reason.trim();
    }
}
