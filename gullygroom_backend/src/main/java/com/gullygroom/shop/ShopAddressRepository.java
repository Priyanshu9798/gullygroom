package com.gullygroom.shop;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Repository for {@link ShopAddress} records.
 */
public interface ShopAddressRepository extends JpaRepository<ShopAddress, Long> {

    List<ShopAddress> findByShopIdIn(Collection<Long> shopIds);
}
