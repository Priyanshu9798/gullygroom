package com.gullygroom.common.api;

import com.gullygroom.common.persistence.AppMetadata;
import com.gullygroom.common.persistence.AppMetadataRepository;
import com.gullygroom.config.AppProperties;
import java.time.Clock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Provides non-sensitive platform status backed by PostgreSQL foundation metadata.
 */
@Service
public class SystemStatusService {

    private static final String SCHEMA_FOUNDATION_KEY = "schema.foundation.version";

    private final AppProperties appProperties;
    private final AppMetadataRepository metadataRepository;
    private final Clock clock;

    public SystemStatusService(
            AppProperties appProperties,
            AppMetadataRepository metadataRepository,
            Clock clock
    ) {
        this.appProperties = appProperties;
        this.metadataRepository = metadataRepository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public ApiStatusResponse getStatus(String correlationId) {
        String schemaVersion = metadataRepository.findByMetaKey(SCHEMA_FOUNDATION_KEY)
                .map(AppMetadata::getMetaValue)
                .orElse("unverified");

        return new ApiStatusResponse(
                appProperties.name(),
                appProperties.apiVersion(),
                "UP",
                schemaVersion,
                clock.instant(),
                correlationId);
    }
}
