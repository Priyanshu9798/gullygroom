package com.gullygroom.auth.mfa;

import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface AdminMfaRecoveryCodeRepository extends JpaRepository<AdminMfaRecoveryCode, Long> {
    List<AdminMfaRecoveryCode> findByUserIdAndUsedAtIsNull(Long userId);
    void deleteByUserId(Long userId);

    @Modifying
    @Query("UPDATE AdminMfaRecoveryCode r SET r.usedAt = :now WHERE r.id = :id AND r.usedAt IS NULL")
    int markUsedAtomically(Long id, Instant now);
}
