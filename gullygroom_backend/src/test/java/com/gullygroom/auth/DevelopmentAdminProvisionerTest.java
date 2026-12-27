package com.gullygroom.auth;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

import com.gullygroom.auth.mfa.AdminAllowlistRepository;
import com.gullygroom.security.PasswordPolicyService;
import com.gullygroom.user.AccountStatus;
import com.gullygroom.user.UserAccount;
import com.gullygroom.user.UserAccountRepository;
import com.gullygroom.user.UserRole;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.time.Clock;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.Environment;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.context.ConfigurableApplicationContext;
import static org.mockito.Mockito.mock;

class DevelopmentAdminProvisionerTest {
    private final UserAccountRepository users = mock(UserAccountRepository.class);
    private final AdminAllowlistRepository allowlist = mock(AdminAllowlistRepository.class);
    private final PasswordPolicyService policy = mock(PasswordPolicyService.class);
    private final RefreshSessionService sessions = mock(RefreshSessionService.class);
    private final DataSource dataSource = mock(DataSource.class);
    private final Environment environment = mock(Environment.class);
    private final ConfigurableApplicationContext context = mock(ConfigurableApplicationContext.class);
    private final ProvisioningPasswordReader passwordReader = () -> "Test-password-123!".toCharArray();

    private DevelopmentAdminProvisioningService service() { return new DevelopmentAdminProvisioningService(users, mock(com.gullygroom.user.UserProfileRepository.class), allowlist, policy, sessions, Clock.systemUTC()); }
    private DevelopmentAdminProvisioner subject() { return new DevelopmentAdminProvisioner(service(), dataSource, environment, context, passwordReader); }

    @Test void rejectsProduction() {
        when(environment.matchesProfiles("prod", "production")).thenReturn(true);
        assertThrows(IllegalStateException.class, () -> subject().run(new DefaultApplicationArguments("--app.admin-provision.operation=disable", "--app.admin-provision.email=a@b.invalid", "--app.admin-provision.expected-db-host=x")));
    }

    @Test void rejectsDatabaseIdentityMismatch() throws Exception {
        when(dataSource.getConnection()).thenReturn(connection("jdbc:postgresql://other/db"));
        assertThrows(IllegalStateException.class, () -> subject().run(new DefaultApplicationArguments("--app.admin-provision.operation=disable", "--app.admin-provision.email=a@b.invalid", "--app.admin-provision.expected-db-host=development")));
    }

    @Test void refusesDuplicateAccount() {
        when(users.existsByEmail("a@b.invalid")).thenReturn(true);
        assertThrows(IllegalStateException.class, () -> service().create("a@b.invalid", "unused"));
        verifyNoInteractions(policy, allowlist);
    }

    @Test void refusesCleanupOfNonAdmin() {
        UserAccount customer = new UserAccount("a@b.invalid", null, "hash", UserRole.CUSTOMER, AccountStatus.ACTIVE, true, java.time.Instant.now(), java.time.Instant.now(), java.time.Instant.now());
        when(users.findByEmail("a@b.invalid")).thenReturn(java.util.Optional.of(customer));
        assertThrows(IllegalStateException.class, () -> service().disable("a@b.invalid"));
        verifyNoInteractions(sessions);
    }

    private static Connection connection(String url) throws Exception {
        DatabaseMetaData m = (DatabaseMetaData) java.lang.reflect.Proxy.newProxyInstance(
                DatabaseMetaData.class.getClassLoader(), new Class<?>[]{DatabaseMetaData.class},
                (proxy, method, args) -> method.getName().equals("getURL") ? url : null);
        return (Connection) java.lang.reflect.Proxy.newProxyInstance(Connection.class.getClassLoader(),
                new Class<?>[]{Connection.class}, (proxy, method, args) -> method.getName().equals("getMetaData") ? m : null);
    }
}
