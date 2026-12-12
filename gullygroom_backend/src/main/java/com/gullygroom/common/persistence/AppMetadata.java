package com.gullygroom.common.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/**
 * Minimal foundational entity proving Flyway migration execution, UTC auditing,
 * and Hibernate schema validation against PostgreSQL.
 */
@Getter
@Entity
@Table(name = "app_metadata")
@EntityListeners(AuditingEntityListener.class)
public class AppMetadata {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "meta_key", nullable = false, unique = true, length = 100)
    private String metaKey;

    @Column(name = "meta_value", nullable = false, length = 255)
    private String metaValue;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected AppMetadata() {
        // Required by JPA
    }

    public AppMetadata(String metaKey, String metaValue) {
        this.metaKey = metaKey;
        this.metaValue = metaValue;
    }
}
