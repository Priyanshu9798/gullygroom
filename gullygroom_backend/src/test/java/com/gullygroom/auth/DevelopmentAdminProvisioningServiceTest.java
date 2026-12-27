package com.gullygroom.auth;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

import com.gullygroom.auth.mfa.*;
import com.gullygroom.security.PasswordPolicyService;
import com.gullygroom.user.*;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class DevelopmentAdminProvisioningServiceTest {
    final UserAccountRepository users=mock(UserAccountRepository.class); final UserProfileRepository profiles=mock(UserProfileRepository.class);
    final AdminAllowlistRepository allowlist=mock(AdminAllowlistRepository.class); final PasswordPolicyService passwords=mock(PasswordPolicyService.class);
    final RefreshSessionService sessions=mock(RefreshSessionService.class);
    DevelopmentAdminProvisioningService s(){return new DevelopmentAdminProvisioningService(users,profiles,allowlist,passwords,sessions,Clock.systemUTC());}
    UserAccount admin(AccountStatus status, boolean verified, UserRole role){return new UserAccount("gg-phase07-admin@anonymouschat.online",null,"hash",role,status,verified,Instant.now(),Instant.now(),Instant.now());}

    @Test void duplicateRefused(){when(users.existsByEmail(anyString())).thenReturn(true);assertThrows(IllegalStateException.class,()->s().create("a@b","x"));verifyNoInteractions(profiles);}
    @Test void repairCreatesMissingProfile(){UserAccount a=admin(AccountStatus.ACTIVE,true,UserRole.ADMIN);when(users.findByEmail(anyString())).thenReturn(Optional.of(a));when(allowlist.findByEmailIgnoreCaseAndActiveTrue(anyString())).thenReturn(Optional.of(new AdminAllowlistEntry()));when(profiles.existsById(any())).thenReturn(false);s().repairProfile(a.getEmail());verify(profiles).saveAndFlush(any(UserProfile.class));}
    @Test void repairIsIdempotent(){UserAccount a=admin(AccountStatus.ACTIVE,true,UserRole.ADMIN);when(users.findByEmail(anyString())).thenReturn(Optional.of(a));when(allowlist.findByEmailIgnoreCaseAndActiveTrue(anyString())).thenReturn(Optional.of(new AdminAllowlistEntry()));when(profiles.existsById(any())).thenReturn(true);s().repairProfile(a.getEmail());verify(profiles,never()).saveAndFlush(any());}
    @Test void repairRejectsInvalidStates(){for(UserAccount a:new UserAccount[]{admin(AccountStatus.SUSPENDED,true,UserRole.ADMIN),admin(AccountStatus.ACTIVE,false,UserRole.ADMIN),admin(AccountStatus.ACTIVE,true,UserRole.CUSTOMER)}){when(users.findByEmail(anyString())).thenReturn(Optional.of(a));assertThrows(IllegalStateException.class,()->s().repairProfile(a.getEmail()));}}
    @Test void repairRejectsMissingAllowlist(){UserAccount a=admin(AccountStatus.ACTIVE,true,UserRole.ADMIN);when(users.findByEmail(anyString())).thenReturn(Optional.of(a));when(allowlist.findByEmailIgnoreCaseAndActiveTrue(anyString())).thenReturn(Optional.empty());assertThrows(IllegalStateException.class,()->s().repairProfile(a.getEmail()));}
    @Test void cleanupDisablesAndRevokes(){UserAccount a=admin(AccountStatus.ACTIVE,true,UserRole.ADMIN);when(users.findByEmail(anyString())).thenReturn(Optional.of(a));s().disable(a.getEmail());verify(users).save(a);verify(sessions).revokeAllForUser(any(),eq("DEVELOPMENT_TEST_ACCOUNT_DISABLED"));}
}
