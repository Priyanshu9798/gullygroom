package com.gullygroom.user;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Repository for {@link UserAccount} persistence and authentication lookups.
 */
public interface UserAccountRepository extends JpaRepository<UserAccount, Long> {

    @org.springframework.data.jpa.repository.Lock(
            jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query(
            "SELECT u FROM UserAccount u WHERE u.id = :userId")
    Optional<UserAccount> findByIdForMfaUpdate(
            @org.springframework.data.repository.query.Param("userId") Long userId);

    Optional<UserAccount> findByEmail(String email);

    Optional<UserAccount> findByMobileE164AndMobileVerifiedTrue(String mobileE164);

    boolean existsByEmail(String email);

    boolean existsByMobileE164AndMobileVerifiedTrue(String mobileE164);

    org.springframework.data.domain.Slice<UserAccount> findByEmailStartingWithIgnoreCaseOrderByIdAsc(
            String prefix, org.springframework.data.domain.Pageable page);

    boolean existsByRole(UserRole role);
}
