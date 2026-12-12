package com.gullygroom.auth;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;

/**
 * Security audit log entry stored in {@code auth_audit_events}. Never stores raw credentials or tokens.
 */
@Getter
@Entity
@Table(name = "auth_audit_events")
public class AuthAuditEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id")
    private Long userId;

    @Column(name = "event_type", nullable = false, length = 64)
    private String eventType;

    @Enumerated(EnumType.STRING)
    @Column(name = "outcome", nullable = false, length = 16)
    private AuditOutcome outcome;

    @Column(name = "identifier_masked", length = 255)
    private String identifierMasked;

    @Column(name = "ip_address", length = 64)
    private String ipAddress;

    @Column(name = "user_agent", length = 255)
    private String userAgent;

    @Column(name = "correlation_id", length = 64)
    private String correlationId;

    @Column(name = "detail", length = 255)
    private String detail;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected AuthAuditEvent() {
        // Required by JPA
    }

    public AuthAuditEvent(
            Long userId,
            String eventType,
            AuditOutcome outcome,
            String identifierMasked,
            String ipAddress,
            String userAgent,
            String correlationId,
            String detail,
            Instant createdAt
    ) {
        this.userId = userId;
        this.eventType = eventType;
        this.outcome = outcome;
        this.identifierMasked = identifierMasked;
        this.ipAddress = ipAddress;
        this.userAgent = userAgent;
        this.correlationId = correlationId;
        this.detail = detail;
        this.createdAt = createdAt;
    }
}
