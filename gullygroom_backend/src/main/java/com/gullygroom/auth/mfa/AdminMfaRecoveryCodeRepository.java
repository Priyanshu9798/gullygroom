package com.gullygroom.auth.mfa;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AdminMfaRecoveryCodeRepository extends JpaRepository<AdminMfaRecoveryCode, Long> {
    List<AdminMfaRecoveryCode> findByUserIdAndUsedAtIsNull(Long userId);
    void deleteByUserId(Long userId);
}
