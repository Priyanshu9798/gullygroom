package com.gullygroom.auth;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Repository for {@link RefreshSession} with pessimistic locking for safe token rotation.
 */
public interface RefreshSessionRepository extends JpaRepository<RefreshSession, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM RefreshSession r WHERE r.tokenHash = :tokenHash")
    Optional<RefreshSession> findByTokenHashForUpdate(@Param("tokenHash") String tokenHash);

    List<RefreshSession> findByUserIdAndRevokedAtIsNullAndExpiresAtAfterOrderByCreatedAtDesc(
            Long userId,
            Instant now);

    Optional<RefreshSession> findByIdAndUserId(UUID id, Long userId);

    @Modifying
    @Query("""
            UPDATE RefreshSession r
               SET r.revokedAt = :now,
                   r.revocationReason = :reason
             WHERE r.tokenFamilyId = :familyId
               AND r.revokedAt IS NULL
            """)
    int revokeFamily(
            @Param("familyId") UUID familyId,
            @Param("reason") String reason,
            @Param("now") Instant now);

    @Modifying
    @Query("""
            UPDATE RefreshSession r
               SET r.revokedAt = :now,
                   r.revocationReason = :reason
             WHERE r.userId = :userId
               AND r.revokedAt IS NULL
            """)
    int revokeAllForUser(
            @Param("userId") Long userId,
            @Param("reason") String reason,
            @Param("now") Instant now);
}
