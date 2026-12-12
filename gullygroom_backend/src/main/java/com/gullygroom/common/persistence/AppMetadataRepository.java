package com.gullygroom.common.persistence;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Repository for reading foundational platform metadata rows.
 */
public interface AppMetadataRepository extends JpaRepository<AppMetadata, Long> {

    Optional<AppMetadata> findByMetaKey(String metaKey);
}
