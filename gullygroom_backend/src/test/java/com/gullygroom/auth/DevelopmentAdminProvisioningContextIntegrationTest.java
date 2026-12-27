package com.gullygroom.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.gullygroom.auth.mfa.AdminAllowlistRepository;
import com.gullygroom.user.UserAccountRepository;
import com.gullygroom.user.UserProfile;
import com.gullygroom.user.UserProfileRepository;
import java.util.Arrays;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
        args = {"--app.admin-provision.operation=create", "--app.admin-provision.email=gg-context-admin@example.invalid", "--app.admin-provision.expected-db-host=localhost"},
        properties = {"spring.flyway.enabled=false", "app.admin-provision.enabled=true", "app.admin-provision.keep-context=true", "server.port=0"})
@ActiveProfiles({"dev", "provisioning", "test"})
class DevelopmentAdminProvisioningContextIntegrationTest {
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17.12-alpine");
    static {
        POSTGRES.start();
        Flyway.configure().dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .load().migrate();
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", POSTGRES::getUsername);
        r.add("spring.datasource.password", POSTGRES::getPassword);
        r.add("app.auth.mfa.encryption-key", () -> "test-only-mfa-encryption-material-0123456789");
    }

    @TestConfiguration
    static class TestPasswordConfig {
        @Bean @Primary ProvisioningPasswordReader provisioningPasswordReader() {
            return () -> "Test-admin-password-123!".toCharArray();
        }
    }

    @org.springframework.beans.factory.annotation.Autowired UserAccountRepository users;
    @org.springframework.beans.factory.annotation.Autowired AdminAllowlistRepository allowlist;
    @org.springframework.beans.factory.annotation.Autowired DevelopmentAdminProvisioningService provisioning;
    @org.springframework.beans.factory.annotation.Autowired JdbcTemplate jdbc;
    @MockitoSpyBean UserProfileRepository profiles;

    @Test void contextCreatedAccountAndAllowlist() {
        var user = users.findByEmail("gg-context-admin@example.invalid").orElseThrow();
        assertThat(user.getRole().name()).isEqualTo("ADMIN");
        assertThat(user.getPasswordHash()).isNotEqualTo("Test-admin-password-123!");
        assertThat(allowlist.findById(user.getEmail()).orElseThrow().isActive()).isTrue();
    }

    @Test void profilePersistenceFailureRollsBackAccountProfileAndAllowlist() {
        String email = "rollback-admin@example.invalid";
        doThrow(new IllegalStateException("synthetic profile persistence failure"))
                .when(profiles).saveAndFlush(any(UserProfile.class));

        assertThat(org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> provisioning.create(email, "Test-admin-password-123!")))
                .hasMessage("synthetic profile persistence failure");

        assertThat(jdbc.queryForObject("select count(*) from users where email = ?", Integer.class, email)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from user_profiles where user_id in (select id from users where email = ?)", Integer.class, email)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from admin_allowlist where email = ?", Integer.class, email)).isZero();
    }
}
