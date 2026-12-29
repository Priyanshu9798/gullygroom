package com.gullygroom.operations;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.health.actuate.endpoint.HealthEndpoint;
import org.springframework.boot.health.actuate.endpoint.HealthDescriptor;
import org.springframework.boot.health.actuate.endpoint.IndicatedHealthDescriptor;
import org.springframework.boot.health.contributor.Status;
import org.springframework.jdbc.core.JdbcTemplate;

class AdminInfrastructureControllerTest {
    @Test
    void reportsMetadataCountsWithoutClaimingProviderBytes() {
        JdbcTemplate db = mock(JdbcTemplate.class);
        HealthEndpoint health = mock(HealthEndpoint.class);
        DocumentVault vault = mock(DocumentVault.class);
        HealthDescriptor descriptor = mock(IndicatedHealthDescriptor.class);
        when(descriptor.getStatus()).thenReturn(Status.UP);
        when(health.health()).thenReturn(descriptor);
        when(db.queryForObject(contains("pg_database_size"), eq(Long.class))).thenReturn(1024L);
        when(db.queryForObject(contains("storage_version is not null"), eq(Long.class))).thenReturn(3L);
        when(db.queryForObject(contains("purge_state = 'PENDING'"), eq(Long.class))).thenReturn(1L);
        when(db.queryForObject(contains("visit_attempts where status='FAILED'"), eq(Long.class))).thenReturn(0L);
        when(db.queryForObject(contains("visit_attempts where status='REVIEW'"), eq(Long.class))).thenReturn(0L);
        when(db.queryForObject(contains("settlement_items where status='FAILED'"), eq(Long.class))).thenReturn(0L);
        when(db.queryForObject(contains("visit_refunds"), eq(Long.class))).thenReturn(0L);
        when(db.queryForMap(contains("where status='REVIEW'")))
            .thenReturn(Map.of("review_count", 2L, "oldest_seconds", 3600L));
        when(db.queryForMap(contains("financial_reconciliation_incidents where status='OPEN'")))
            .thenReturn(Map.of("open_count", 1L, "oldest_seconds", 1200L));
        when(db.queryForMap(contains("booking_inbox where delivery='REVIEW'")))
            .thenReturn(Map.of("review_count", 3L, "oldest_seconds", 900L));
        when(db.queryForMap(contains("booking_inbox where delivery='PENDING'")))
            .thenReturn(Map.of("pending_count", 4L, "oldest_seconds", 600L));
        when(db.queryForMap(contains("settlement_digest where delivery='REVIEW'")))
            .thenReturn(Map.of("review_count", 5L, "oldest_seconds", 300L));
        when(db.queryForMap(contains("settlement_digest where delivery='PENDING'")))
            .thenReturn(Map.of("pending_count", 6L, "oldest_seconds", 180L));

        var result = new AdminInfrastructureController(db, health, vault).status();
        assertEquals(3L, result.get("stratusObjectCount"));
        assertEquals(1L, result.get("stratusPendingDeletions"));
        assertEquals("APPLICATION_METADATA", result.get("stratusObjectCountSource"));
        assertNull(result.get("stratusStorageBytes"));
        assertEquals("UNAVAILABLE", result.get("stratusStorageBytesSource"));
        assertEquals(2L, result.get("reviewRefunds"));
        assertEquals(3600L, result.get("oldestReviewRefundSeconds"));
        assertEquals(1L, result.get("openReconciliationIncidents"));
        assertEquals(1200L, result.get("oldestReconciliationIncidentSeconds"));
        assertEquals(3L, result.get("financialEmailReviews"));
        assertEquals(4L, result.get("financialEmailPending"));
        assertEquals(5L, result.get("settlementDigestEmailReviews"));
        assertEquals(6L, result.get("settlementDigestEmailPending"));
    }
}
