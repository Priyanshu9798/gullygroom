package com.gullygroom.auth.mfa;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AdminAllowlistRepository extends JpaRepository<AdminAllowlistEntry, String> {
    Optional<AdminAllowlistEntry> findByEmailIgnoreCaseAndActiveTrue(String email);
}
