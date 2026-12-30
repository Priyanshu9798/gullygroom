package com.gullygroom.operations;

import static org.assertj.core.api.Assertions.assertThat;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
class PlatformBookingMigrationTest {
    @Container
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18.7-alpine");

    @Test void additiveV59ToV60UpgradePreservesExistingSchemaAndValidates() {
        var source = new DriverManagerDataSource(postgres.getJdbcUrl(),
            postgres.getUsername(), postgres.getPassword());
        var old = Flyway.configure().dataSource(source).target(MigrationVersion.fromVersion("59")).load();
        assertThat(old.migrate().migrationsExecuted).isEqualTo(59);
        JdbcTemplate db = new JdbcTemplate(source);
        assertThat(db.queryForObject("select count(*) from flyway_schema_history where success",Integer.class))
            .isEqualTo(59);
        var candidate = Flyway.configure().dataSource(source).load();
        assertThat(candidate.migrate().migrationsExecuted).isEqualTo(1);
        candidate.validate();
        assertThat(db.queryForObject("select count(*) from flyway_schema_history where success",Integer.class))
            .isEqualTo(60);
        assertThat(db.queryForObject("select count(*) from platform_booking_settings where id=1 and revision=1 and payment_minutes=10 and approval_minutes=10",Integer.class))
            .isEqualTo(1);
    }
}
