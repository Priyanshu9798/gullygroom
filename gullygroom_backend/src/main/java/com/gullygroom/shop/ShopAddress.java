package com.gullygroom.shop;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/**
 * Authoritative physical address, coordinates, and IANA timezone for a {@link Shop}.
 */
@Getter
@Entity
@Table(name = "shop_addresses")
@EntityListeners(AuditingEntityListener.class)
public class ShopAddress {

    @Id
    @Column(name = "shop_id")
    private Long shopId;

    @Column(name = "address_line_1", nullable = false, length = 200)
    private String addressLine1;

    @Column(name = "address_line_2", length = 200)
    private String addressLine2;

    @Column(name = "landmark", length = 150)
    private String landmark;

    @Column(name = "locality", nullable = false, length = 100)
    private String locality;

    @Column(name = "city", nullable = false, length = 100)
    private String city;

    @Column(name = "district", length = 100)
    private String district;

    @Column(name = "state", nullable = false, length = 100)
    private String state;

    @Column(name = "postal_code", nullable = false, length = 12)
    private String postalCode;

    @Column(name = "country_code", nullable = false, length = 2)
    private String countryCode;

    @Column(name = "latitude", precision = 9, scale = 6)
    private BigDecimal latitude;

    @Column(name = "longitude", precision = 9, scale = 6)
    private BigDecimal longitude;

    @Column(name = "timezone", nullable = false, length = 64)
    private String timezone;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ShopAddress() {
        // Required by JPA
    }

    public ShopAddress(Long shopId) {
        this.shopId = shopId;
        this.countryCode = "IN";
        this.timezone = "Asia/Kolkata";
    }

    public void update(
            String addressLine1,
            String addressLine2,
            String landmark,
            String locality,
            String city,
            String district,
            String state,
            String postalCode,
            String countryCode,
            BigDecimal latitude,
            BigDecimal longitude,
            String timezone
    ) {
        this.addressLine1 = addressLine1.trim();
        this.addressLine2 = addressLine2 != null ? addressLine2.trim() : null;
        this.landmark = landmark != null ? landmark.trim() : null;
        this.locality = locality.trim();
        this.city = city.trim();
        this.district = district != null ? district.trim() : null;
        this.state = state.trim();
        this.postalCode = postalCode.trim();
        this.countryCode = countryCode != null ? countryCode.trim().toUpperCase() : "IN";
        this.latitude = latitude;
        this.longitude = longitude;
        this.timezone = timezone != null && !timezone.isBlank() ? timezone.trim() : "Asia/Kolkata";
    }
}
