package com.gullygroom.auth.mfa;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface AdminMfaCredentialRepository extends JpaRepository<AdminMfaCredential, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM AdminMfaCredential c WHERE c.userId = :userId")
    Optional<AdminMfaCredential> findByUserIdForUpdate(Long userId);
}
