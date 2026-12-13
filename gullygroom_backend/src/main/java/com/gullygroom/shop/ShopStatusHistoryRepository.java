package com.gullygroom.shop;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Repository for {@link ShopStatusHistory} audit records.
 */
public interface ShopStatusHistoryRepository extends JpaRepository<ShopStatusHistory, Long> {

    List<ShopStatusHistory> findByShopIdOrderByCreatedAtDesc(Long shopId);
}
