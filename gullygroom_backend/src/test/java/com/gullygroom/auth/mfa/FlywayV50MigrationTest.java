package com.gullygroom.auth.mfa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfoService;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
class FlywayV50MigrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17.12-alpine");

    @Test
    void cleanV1ToV50AndV49UpgradeToV50Succeed() throws Exception {
        // 1. Migrate to V49 first (simulating hosted Neon Development state)
        Flyway v49Flyway = Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations("classpath:db/migration")
                .target("49")
                .load();
        var v49Result = v49Flyway.migrate();
        assertEquals(49, v49Result.migrationsExecuted);

        // 2. Upgrade V49 -> V50
        Flyway v50Flyway = Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations("classpath:db/migration")
                .target("50")
                .load();
        var v50Result = v50Flyway.migrate();
        assertEquals(1, v50Result.migrationsExecuted);

        MigrationInfoService info = v50Flyway.info();
        assertEquals("50", info.current().getVersion().getVersion());

        // 3. Verify V50 tables and refresh_sessions columns exist
        try (Connection conn = DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
             Statement stmt = conn.createStatement()) {
            try (ResultSet rs = stmt.executeQuery(
                    "SELECT count(*) FROM information_schema.tables "
                    + "WHERE table_schema = 'public' "
                    + "AND table_name IN ('admin_mfa_credentials', 'admin_mfa_recovery_codes', 'admin_allowlist')")) {
                assertTrue(rs.next());
                assertEquals(3, rs.getInt(1));
            }
            try (ResultSet rs = stmt.executeQuery(
                    "SELECT count(*) FROM information_schema.columns "
                    + "WHERE table_schema = 'public' AND table_name = 'refresh_sessions' "
                    + "AND column_name IN ('mfa_verified', 'mfa_verified_at')")) {
                assertTrue(rs.next());
                assertEquals(2, rs.getInt(1));
            }
        }
    }
}
