package com.gullygroom.shop;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Repository for {@link Shop} entities with owner, admin, and public catalogue queries.
 */
public interface ShopRepository extends JpaRepository<Shop, Long> {

    List<Shop> findByOwnerUserIdOrderByCreatedAtDesc(Long ownerUserId);

    Optional<Shop> findByIdAndOwnerUserId(Long id, Long ownerUserId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Shop s WHERE s.id = :id")
    Optional<Shop> findByIdForUpdate(@Param("id") Long id);

    Optional<Shop> findBySlugAndStatus(String slug, ShopStatus status);

    boolean existsBySlug(String slug);

    Page<Shop> findByStatusOrderByCreatedAtDesc(ShopStatus status, Pageable pageable);

    @Query("""
            SELECT s FROM Shop s
              JOIN ShopAddress a ON a.shopId = s.id
             WHERE s.status = com.gullygroom.shop.ShopStatus.ACTIVE
               AND (:city IS NULL OR LOWER(a.city) = LOWER(CAST(:city AS string)))
               AND (:locality IS NULL OR LOWER(a.locality) = LOWER(CAST(:locality AS string)))
               AND (:shopType IS NULL OR s.shopType = :shopType)
               AND (:q IS NULL OR LOWER(s.name) LIKE LOWER(CONCAT('%', CAST(:q AS string), '%')))
               AND (:amenityCode IS NULL OR EXISTS (
                   SELECT 1 FROM ShopAmenity sa
                     JOIN Amenity am ON am.id = sa.id.amenityId
                    WHERE sa.id.shopId = s.id
                      AND am.active = TRUE
                      AND UPPER(am.code) = UPPER(CAST(:amenityCode AS string))
               ))
            """)
    Page<Shop> searchPublicShops(
            @Param("city") String city,
            @Param("locality") String locality,
            @Param("shopType") ShopType shopType,
            @Param("q") String q,
            @Param("amenityCode") String amenityCode,
            Pageable pageable);
}
