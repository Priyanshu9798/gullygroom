package com.gullygroom.shop;

import java.util.List;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Repository for {@link ShopBusinessHour} with eager interval fetching to avoid N+1 queries.
 */
public interface ShopBusinessHourRepository extends JpaRepository<ShopBusinessHour, Long> {

    @EntityGraph(attributePaths = "intervals")
    List<ShopBusinessHour> findByShopIdOrderByDayOfWeekAsc(Long shopId);

    void deleteByShopId(Long shopId);
}
