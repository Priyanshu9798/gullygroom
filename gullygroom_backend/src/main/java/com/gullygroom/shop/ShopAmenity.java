package com.gullygroom.shop;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.io.Serializable;
import lombok.EqualsAndHashCode;
import lombok.Getter;

/**
 * Normalized join entity mapping {@link Shop} to {@link Amenity}.
 */
@Getter
@Entity
@Table(name = "shop_amenities")
public class ShopAmenity {

    @EmbeddedId
    private ShopAmenityId id;

    protected ShopAmenity() {
        // Required by JPA
    }

    public ShopAmenity(Long shopId, Long amenityId) {
        this.id = new ShopAmenityId(shopId, amenityId);
    }

    @Getter
    @EqualsAndHashCode
    @Embeddable
    public static class ShopAmenityId implements Serializable {

        @Column(name = "shop_id")
        private Long shopId;

        @Column(name = "amenity_id")
        private Long amenityId;

        protected ShopAmenityId() {
        }

        public ShopAmenityId(Long shopId, Long amenityId) {
            this.shopId = shopId;
            this.amenityId = amenityId;
        }
    }
}
