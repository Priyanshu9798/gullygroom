package com.gullygroom.auth;

import com.gullygroom.auth.mfa.AdminAllowlistEntry;
import com.gullygroom.auth.mfa.AdminAllowlistRepository;
import com.gullygroom.security.PasswordPolicyService;
import com.gullygroom.user.*;
import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DevelopmentAdminProvisioningService {
    private final UserAccountRepository users; private final UserProfileRepository profiles;
    private final AdminAllowlistRepository allowlist; private final PasswordPolicyService passwords;
    private final RefreshSessionService sessions; private final Clock clock;
    public DevelopmentAdminProvisioningService(UserAccountRepository users, UserProfileRepository profiles,
            AdminAllowlistRepository allowlist, PasswordPolicyService passwords, RefreshSessionService sessions, Clock clock) {
        this.users=users; this.profiles=profiles; this.allowlist=allowlist; this.passwords=passwords; this.sessions=sessions; this.clock=clock;
    }
    @Transactional public void create(String email, String rawPassword) {
        if (users.existsByEmail(email) || allowlist.existsById(email)) throw new IllegalStateException("Existing account or allowlist entry; refusing overwrite.");
        Instant now=clock.instant(); UserAccount admin=users.saveAndFlush(new UserAccount(email,null,passwords.hashPassword(rawPassword),UserRole.ADMIN,AccountStatus.ACTIVE,true,now,now,now));
        profiles.saveAndFlush(new UserProfile(admin.getId(),"GullyGroom Phase 07 Synthetic Administrator"));
        AdminAllowlistEntry e=new AdminAllowlistEntry(); e.setEmail(admin.getEmail()); e.setActive(true); allowlist.saveAndFlush(e);
    }
    @Transactional public void repairProfile(String email) {
        UserAccount admin=users.findByEmail(email).orElseThrow(()->new IllegalStateException("Account not found."));
        if(admin.getRole()!=UserRole.ADMIN||admin.getAccountStatus()!=AccountStatus.ACTIVE||!admin.isEmailVerified()) throw new IllegalStateException("Refusing repair for unexpected account state.");
        if(allowlist.findByEmailIgnoreCaseAndActiveTrue(email).isEmpty()) throw new IllegalStateException("Administrator is not actively allowlisted.");
        if(!profiles.existsById(admin.getId())) profiles.saveAndFlush(new UserProfile(admin.getId(),"GullyGroom Phase 07 Synthetic Administrator"));
    }
    @Transactional public void disable(String email) {
        UserAccount admin=users.findByEmail(email).orElseThrow(()->new IllegalArgumentException("Account not found."));
        if(admin.getRole()!=UserRole.ADMIN) throw new IllegalStateException("Refusing to alter non-administrator account.");
        admin.setAccountStatus(AccountStatus.SUSPENDED); users.save(admin); allowlist.findById(email).ifPresent(e->{e.setActive(false);allowlist.save(e);}); sessions.revokeAllForUser(admin.getId(),"DEVELOPMENT_TEST_ACCOUNT_DISABLED");
    }
}
