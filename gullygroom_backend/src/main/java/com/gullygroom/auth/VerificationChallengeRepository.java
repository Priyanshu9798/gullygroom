package com.gullygroom.auth;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Repository for {@link VerificationChallenge} with pessimistic locking for atomic OTP verification.
 */
public interface VerificationChallengeRepository extends JpaRepository<VerificationChallenge, UUID> {

    @Modifying
    @Query("""
            UPDATE VerificationChallenge v
               SET v.invalidatedAt = :now
             WHERE v.userId = :userId
               AND v.purpose = :purpose
               AND v.consumedAt IS NULL
               AND v.invalidatedAt IS NULL
            """)
    int invalidateActiveChallenges(
            @Param("userId") Long userId,
            @Param("purpose") ChallengePurpose purpose,
            @Param("now") Instant now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<VerificationChallenge> findFirstByUserIdAndPurposeAndConsumedAtIsNullAndInvalidatedAtIsNullOrderByCreatedAtDesc(
            Long userId,
            ChallengePurpose purpose);

    Optional<VerificationChallenge> findFirstByUserIdAndPurposeOrderByCreatedAtDesc(
            Long userId,
            ChallengePurpose purpose);
}
