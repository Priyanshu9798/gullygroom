package com.gullygroom.common.api;

import java.time.Instant;

/**
 * Non-sensitive public API status payload for {@code GET /api/v1/status}.
 */
public record ApiStatusResponse(
        String service,
        String apiVersion,
        String status,
        String schemaVersion,
        Instant timestamp,
        String correlationId
) {
}
