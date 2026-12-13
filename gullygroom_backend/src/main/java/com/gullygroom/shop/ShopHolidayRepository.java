package com.gullygroom.shop;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Repository for {@link ShopHoliday} special-date overrides.
 */
public interface ShopHolidayRepository extends JpaRepository<ShopHoliday, UUID> {

    List<ShopHoliday> findByShopIdOrderByStartDateAsc(Long shopId);

    Optional<ShopHoliday> findByIdAndShopId(UUID id, Long shopId);

    @Query("""
            SELECT COUNT(h) > 0 FROM ShopHoliday h
             WHERE h.shopId = :shopId
               AND (:excludeId IS NULL OR h.id <> :excludeId)
               AND h.startDate <= :endDate
               AND h.endDate >= :startDate
            """)
    boolean existsOverlappingHoliday(
            @Param("shopId") Long shopId,
            @Param("excludeId") UUID excludeId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);
}
