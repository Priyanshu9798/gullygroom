package com.gullygroom.shop;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Repository for {@link ShopAmenity} mappings.
 */
public interface ShopAmenityRepository extends JpaRepository<ShopAmenity, ShopAmenity.ShopAmenityId> {

    void deleteByIdShopId(Long shopId);

    @Query("""
            SELECT a FROM Amenity a
              JOIN ShopAmenity sa ON sa.id.amenityId = a.id
             WHERE sa.id.shopId = :shopId
               AND a.active = TRUE
             ORDER BY a.name ASC
            """)
    List<Amenity> findActiveAmenitiesForShop(@Param("shopId") Long shopId);

    @Query("""
            SELECT sa.id.shopId, a FROM Amenity a
              JOIN ShopAmenity sa ON sa.id.amenityId = a.id
             WHERE sa.id.shopId IN :shopIds
               AND a.active = TRUE
            """)
    List<Object[]> findActiveAmenitiesForShops(@Param("shopIds") Collection<Long> shopIds);
}
