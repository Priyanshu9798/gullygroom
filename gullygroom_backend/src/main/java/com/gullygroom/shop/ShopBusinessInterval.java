package com.gullygroom.shop;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalTime;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import lombok.Getter;

/**
 * Single wall-clock opening interval within a {@link ShopBusinessHour}.
 */
@Getter
@Entity
@Table(name = "shop_business_intervals")
public class ShopBusinessInterval {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "business_hour_id", nullable = false)
    private ShopBusinessHour businessHour;

    @Column(name = "start_time", nullable = false)
    @JdbcTypeCode(SqlTypes.LOCAL_TIME)
    private LocalTime startTime;

    @Column(name = "end_time", nullable = false)
    @JdbcTypeCode(SqlTypes.LOCAL_TIME)
    private LocalTime endTime;

    protected ShopBusinessInterval() {
        // Required by JPA
    }

    public ShopBusinessInterval(LocalTime startTime, LocalTime endTime) {
        this.startTime = startTime;
        this.endTime = endTime;
    }

    void assignBusinessHour(ShopBusinessHour businessHour) {
        this.businessHour = businessHour;
    }
}
