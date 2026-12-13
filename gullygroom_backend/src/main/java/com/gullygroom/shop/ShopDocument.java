package com.gullygroom.shop;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;

/**
 * Private verification document metadata for a {@link Shop}. Never exposed publicly.
 */
@Getter
@Entity
@Table(name = "shop_documents")
public class ShopDocument {

    @Id
    private UUID id;

    @Column(name = "shop_id", nullable = false)
    private Long shopId;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false, length = 40)
    private DocumentCategory category;

    @Column(name = "storage_key", nullable = false, length = 255)
    private String storageKey;

    @Column(name = "verification_status", nullable = false, length = 20)
    private String verificationStatus;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ShopDocument() {
        // Required by JPA
    }

    public ShopDocument(UUID id, Long shopId, DocumentCategory category, String storageKey, Instant createdAt) {
        this.id = id;
        this.shopId = shopId;
        this.category = category;
        this.storageKey = storageKey;
        this.verificationStatus = "PENDING";
        this.createdAt = createdAt;
    }
}
