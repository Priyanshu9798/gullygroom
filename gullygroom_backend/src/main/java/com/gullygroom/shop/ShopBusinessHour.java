package com.gullygroom.shop;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;

/**
 * Per-weekday opening configuration (1=Monday .. 7=Sunday) for a {@link Shop}.
 */
@Getter
@Entity
@Table(name = "shop_business_hours")
public class ShopBusinessHour {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "shop_id", nullable = false)
    private Long shopId;

    @Column(name = "day_of_week", nullable = false)
    private short dayOfWeek;

    @Column(name = "closed", nullable = false)
    private boolean closed;

    @OneToMany(mappedBy = "businessHour", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("startTime ASC")
    private List<ShopBusinessInterval> intervals = new ArrayList<>();

    protected ShopBusinessHour() {
        // Required by JPA
    }

    public ShopBusinessHour(Long shopId, short dayOfWeek, boolean closed) {
        this.shopId = shopId;
        this.dayOfWeek = dayOfWeek;
        this.closed = closed;
    }

    public void addInterval(ShopBusinessInterval interval) {
        interval.assignBusinessHour(this);
        this.intervals.add(interval);
    }
}
