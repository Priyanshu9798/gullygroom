package com.gullygroom.auth.mfa;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import jakarta.persistence.LockModeType;

public interface AdminMfaReplacementChallengeRepository extends JpaRepository<AdminMfaReplacementChallenge, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from AdminMfaReplacementChallenge c where c.id=?1")
    Optional<AdminMfaReplacementChallenge> findForUpdate(UUID id);
    void deleteByUserIdAndConsumedAtIsNull(Long userId);

    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("delete from AdminMfaReplacementChallenge c where c.consumedAt is null and c.expiresAt < ?1")
    int deleteExpired(Instant now);
}
