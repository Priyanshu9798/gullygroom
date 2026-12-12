package com.gullygroom.auth;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Repository for {@link AuthAuditEvent} records.
 */
public interface AuthAuditEventRepository extends JpaRepository<AuthAuditEvent, Long> {

    List<AuthAuditEvent> findTop20ByUserIdOrderByCreatedAtDesc(Long userId);
}
