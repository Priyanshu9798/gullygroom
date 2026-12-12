package com.gullygroom.auth;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Repository for {@link StaffInvitation} records.
 */
public interface StaffInvitationRepository extends JpaRepository<StaffInvitation, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM StaffInvitation s WHERE s.tokenHash = :tokenHash")
    Optional<StaffInvitation> findByTokenHashForUpdate(@Param("tokenHash") String tokenHash);
}
