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
    private final OperationalMetrics metrics;

    AdminInfrastructureController(JdbcTemplate db, HealthEndpoint health, DocumentVault vault) {
        this(db, health, vault, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    AdminInfrastructureController(JdbcTemplate db, HealthEndpoint health, DocumentVault vault, OperationalMetrics metrics) {
        this.db = db; this.health = health; this.vault = vault; this.metrics = metrics;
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
        if (metrics != null) metrics.snapshot("settlement_failure", (Long) result.get("failedSettlements"), 0);
        result.put("pendingRefunds", db.queryForObject("select count(*) from visit_refunds where status in ('QUEUED','PENDING','REVIEW')", Long.class));
        // Read only on administrator page load; the existing (status, updated) index supports this.
        var review = db.queryForMap("""
            select count(*) review_count,
                   coalesce(extract(epoch from clock_timestamp()-min(updated))::bigint,0) oldest_seconds
            from visit_refunds where status='REVIEW'
            """);
        result.put("reviewRefunds", ((Number) review.get("review_count")).longValue());
        result.put("oldestReviewRefundSeconds", ((Number) review.get("oldest_seconds")).longValue());
        if (metrics != null) metrics.snapshot("refund_review", ((Number) review.get("review_count")).longValue(), ((Number) review.get("oldest_seconds")).longValue());
        var incidents = db.queryForMap("""
            select count(*) open_count,
              coalesce(extract(epoch from clock_timestamp()-min(opened_at))::bigint,0) oldest_seconds
            from financial_reconciliation_incidents where status='OPEN'
            """);
        result.put("openReconciliationIncidents", ((Number) incidents.get("open_count")).longValue());
        result.put("oldestReconciliationIncidentSeconds", ((Number) incidents.get("oldest_seconds")).longValue());
        if (metrics != null) metrics.snapshot("reconciliation_open", ((Number) incidents.get("open_count")).longValue(), ((Number) incidents.get("oldest_seconds")).longValue());
        var inboxReview = db.queryForMap("""
            select count(*) review_count,
              coalesce(extract(epoch from clock_timestamp()-min(created))::bigint,0) oldest_seconds
            from booking_inbox where delivery='REVIEW'
              and event ~ '^(PAYMENT|REFUND|SETTLEMENT|DISPUTE|RECONCILIATION)_'
            """);
        result.put("financialEmailReviews", ((Number) inboxReview.get("review_count")).longValue());
        result.put("oldestFinancialEmailReviewSeconds", ((Number) inboxReview.get("oldest_seconds")).longValue());
        if (metrics != null) metrics.snapshot("financial_email_review", ((Number) inboxReview.get("review_count")).longValue(), ((Number) inboxReview.get("oldest_seconds")).longValue());
        var inboxPending = db.queryForMap("""
            select count(*) pending_count,
              coalesce(extract(epoch from clock_timestamp()-min(created))::bigint,0) oldest_seconds
            from booking_inbox where delivery='PENDING' and not obsolete
              and event ~ '^(PAYMENT|REFUND|SETTLEMENT|DISPUTE|RECONCILIATION)_'
            """);
        result.put("financialEmailPending", ((Number) inboxPending.get("pending_count")).longValue());
        result.put("oldestFinancialEmailPendingSeconds", ((Number) inboxPending.get("oldest_seconds")).longValue());
        var digestReview = db.queryForMap("""
            select count(*) review_count,
              coalesce(extract(epoch from clock_timestamp()-min(created))::bigint,0) oldest_seconds
            from settlement_digest where delivery='REVIEW'
            """);
        result.put("settlementDigestEmailReviews", ((Number) digestReview.get("review_count")).longValue());
        result.put("oldestSettlementDigestEmailReviewSeconds", ((Number) digestReview.get("oldest_seconds")).longValue());
        var digestPending = db.queryForMap("""
            select count(*) pending_count,
              coalesce(extract(epoch from clock_timestamp()-min(created))::bigint,0) oldest_seconds
            from settlement_digest where delivery='PENDING'
            """);
        result.put("settlementDigestEmailPending", ((Number) digestPending.get("pending_count")).longValue());
        result.put("oldestSettlementDigestEmailPendingSeconds", ((Number) digestPending.get("oldest_seconds")).longValue());
        return result;
    }
}
