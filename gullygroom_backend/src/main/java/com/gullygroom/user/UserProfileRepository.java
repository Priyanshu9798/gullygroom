package com.gullygroom.user;

import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Repository for {@link UserProfile} records.
 */
public interface UserProfileRepository extends JpaRepository<UserProfile, Long> {
}
