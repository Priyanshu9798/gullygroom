package com.gullygroom.shop;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Repository for {@link ShopDocument} metadata.
 */
public interface ShopDocumentRepository extends JpaRepository<ShopDocument, UUID> {

    List<ShopDocument> findByShopIdOrderByCreatedAtDesc(Long shopId);
}
