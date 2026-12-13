package com.gullygroom.auth;

import com.gullygroom.common.web.CorrelationIdFilter;
import com.gullygroom.security.TrustedProxyIpResolver;
import com.gullygroom.user.IdentifierNormalizer;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Persists authentication security audit events in an independent transaction so failed
 * or rolled-back attempts are still durably recorded.
 */
@Service
public class AuthAuditService {

    private final AuthAuditEventRepository repository;
    private final TrustedProxyIpResolver ipResolver;
    private final Clock clock;

    public AuthAuditService(
            AuthAuditEventRepository repository,
            TrustedProxyIpResolver ipResolver,
            Clock clock
    ) {
        this.repository = repository;
        this.ipResolver = ipResolver;
        this.clock = clock;
    }

    @Transactional
    public void record(
            Long userId,
            String eventType,
            AuditOutcome outcome,
            String rawIdentifier,
            HttpServletRequest request,
            String detail
    ) {
        saveEvent(userId, eventType, outcome, rawIdentifier, request, detail);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordDetached(
            Long userId,
            String eventType,
            AuditOutcome outcome,
            String rawIdentifier,
            HttpServletRequest request,
            String detail
    ) {
        saveEvent(userId, eventType, outcome, rawIdentifier, request, detail);
    }

    private void saveEvent(
            Long userId,
            String eventType,
            AuditOutcome outcome,
            String rawIdentifier,
            HttpServletRequest request,
            String detail
    ) {
        String ua = request != null ? request.getHeader("User-Agent") : null;
        if (ua != null && ua.length() > 255) {
            ua = ua.substring(0, 255);
        }
        AuthAuditEvent event = new AuthAuditEvent(
                userId,
                eventType,
                outcome,
                IdentifierNormalizer.maskIdentifier(rawIdentifier),
                ipResolver.resolveClientIp(request),
                ua,
                CorrelationIdFilter.currentCorrelationId(request),
                detail != null && detail.length() > 255 ? detail.substring(0, 255) : detail,
                clock.instant());
        repository.save(event);
    }
}
