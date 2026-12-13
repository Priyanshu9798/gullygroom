package com.gullygroom.shop;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Repository for {@link ShopPolicy} records.
 */
public interface ShopPolicyRepository extends JpaRepository<ShopPolicy, Long> {

    List<ShopPolicy> findByShopIdIn(Collection<Long> shopIds);
}
