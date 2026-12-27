package com.gullygroom.operations;

import java.util.*;
import org.springframework.boot.health.actuate.endpoint.HealthEndpoint;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/monitoring")
@PreAuthorize("hasRole('ADMIN')")
class AdminInfrastructureController {
    private final JdbcTemplate db;
    private final HealthEndpoint health;
    private final DocumentVault vault;

    AdminInfrastructureController(JdbcTemplate db, HealthEndpoint health, DocumentVault vault) {
        this.db = db; this.health = health; this.vault = vault;
    }

    @GetMapping
    Map<String,Object> status() {
        Map<String,Object> result = new LinkedHashMap<>();
        result.put("databaseBytes", db.queryForObject("select pg_database_size(current_database())", Long.class));
        result.put("stratusConfigured", vault.reconciliationEnabled());
        result.put("stratusStorageBytes", null);
        result.put("stratusStorageMetricAvailable", false);
        result.put("stratusStorageBytesSource", "UNAVAILABLE");
        result.put("stratusObjectCount", db.queryForObject("select count(*) from shop_documents where storage_provider like 'stratus:%' and storage_version is not null and purge_state <> 'DELETED'", Long.class));
        result.put("stratusObjectCountSource", "APPLICATION_METADATA");
        result.put("stratusPendingDeletions", db.queryForObject("select count(*) from shop_documents where storage_provider like 'stratus:%' and purge_state = 'PENDING'", Long.class));
        result.put("dependencyHealth", health.health().getStatus().getCode());
        result.put("failedPayments", db.queryForObject("select count(*) from visit_attempts where status='FAILED'", Long.class));
        result.put("paymentReviews", db.queryForObject("select count(*) from visit_attempts where status='REVIEW'", Long.class));
        result.put("failedSettlements", db.queryForObject("select count(*) from settlement_items where status='FAILED'", Long.class));
        result.put("pendingRefunds", db.queryForObject("select count(*) from visit_refunds where status in ('QUEUED','PENDING','REVIEW')", Long.class));
        // Read only on administrator page load; the existing (status, updated) index supports this.
        var review = db.queryForMap("""
            select count(*) review_count,
                   coalesce(extract(epoch from clock_timestamp()-min(updated))::bigint,0) oldest_seconds
            from visit_refunds where status='REVIEW'
            """);
        result.put("reviewRefunds", ((Number) review.get("review_count")).longValue());
        result.put("oldestReviewRefundSeconds", ((Number) review.get("oldest_seconds")).longValue());
        return result;
    }
}
