package com.gullygroom.auth;

import com.gullygroom.config.AuthProperties;
import com.gullygroom.security.PasswordPolicyService;
import com.gullygroom.user.AccountStatus;
import com.gullygroom.user.IdentifierNormalizer;
import com.gullygroom.user.UserAccount;
import com.gullygroom.user.UserAccountRepository;
import com.gullygroom.user.UserProfile;
import com.gullygroom.user.UserProfileRepository;
import com.gullygroom.user.UserRole;
import java.time.Clock;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.context.annotation.Profile;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * Controlled one-time administrative account bootstrapper.
 * Inactive unless {@code ADMIN_BOOTSTRAP_ENABLED=true} with explicit credentials.
 * Never uses hardcoded default passwords.
 */
@Component
@Profile("!provisioning")
public class AdminBootstrapRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrapRunner.class);

    private final AuthProperties authProperties;
    private final UserAccountRepository userAccountRepository;
    private final UserProfileRepository userProfileRepository;
    private final PasswordPolicyService passwordPolicyService;
    private final Clock clock;

    public AdminBootstrapRunner(
            AuthProperties authProperties,
            UserAccountRepository userAccountRepository,
            UserProfileRepository userProfileRepository,
            PasswordPolicyService passwordPolicyService,
            Clock clock
    ) {
        this.authProperties = authProperties;
        this.userAccountRepository = userAccountRepository;
        this.userProfileRepository = userProfileRepository;
        this.passwordPolicyService = passwordPolicyService;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        AuthProperties.AdminBootstrap cfg = authProperties.adminBootstrap();
        if (!cfg.enabled()) {
            return;
        }
        if (userAccountRepository.existsByRole(UserRole.ADMIN)) {
            log.info("Admin bootstrap skipped: an ADMIN account already exists.");
            return;
        }
        if (!StringUtils.hasText(cfg.email()) || !StringUtils.hasText(cfg.password())) {
            throw new IllegalStateException(
                    "ADMIN_BOOTSTRAP_ENABLED=true requires explicit ADMIN_BOOTSTRAP_EMAIL and ADMIN_BOOTSTRAP_PASSWORD.");
        }

        String email = IdentifierNormalizer.normalizeEmail(cfg.email());
        String passwordHash = passwordPolicyService.hashPassword(cfg.password());
        Instant now = clock.instant();

        UserAccount admin = new UserAccount(
                email,
                null,
                passwordHash,
                UserRole.ADMIN,
                AccountStatus.ACTIVE,
                true,
                now,
                now,
                now);
        admin = userAccountRepository.saveAndFlush(admin);

        String fullName = StringUtils.hasText(cfg.fullName())
                ? cfg.fullName().trim()
                : "GullyGroom Administrator";
        userProfileRepository.save(new UserProfile(admin.getId(), fullName));
        log.info("Bootstrapped initial ADMIN account [id={}]", admin.getId());
    }
}
