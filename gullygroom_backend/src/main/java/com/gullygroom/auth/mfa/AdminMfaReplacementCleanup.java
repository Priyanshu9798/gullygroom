package com.gullygroom.auth.mfa;

import java.time.Clock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class AdminMfaReplacementCleanup {
    private final AdminMfaReplacementChallengeRepository repository;
    private final Clock clock;

    public AdminMfaReplacementCleanup(AdminMfaReplacementChallengeRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${ADMIN_MFA_REPLACEMENT_CLEANUP_MS:60000}")
    @Transactional
    public int removeExpiredChallenges() {
        return repository.deleteExpired(clock.instant());
    }
}
