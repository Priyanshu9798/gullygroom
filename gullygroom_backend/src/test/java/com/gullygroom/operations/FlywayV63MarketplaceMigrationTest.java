package com.gullygroom.operations;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
class FlywayV63MarketplaceMigrationTest {
    @Container static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:18-alpine");

    @Test
    void supportAndMarketplaceWorkflowsMigrateTogether() throws Exception {
        Flyway flyway=Flyway.configure().dataSource(POSTGRES.getJdbcUrl(),POSTGRES.getUsername(),POSTGRES.getPassword())
                .locations("classpath:db/migration").target("63").load();
        flyway.migrate();
        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("63");
        try(Connection c=DriverManager.getConnection(POSTGRES.getJdbcUrl(),POSTGRES.getUsername(),POSTGRES.getPassword());
            Statement s=c.createStatement(); ResultSet r=s.executeQuery("select count(*) from information_schema.tables where table_schema='public' and table_name in ('support_tickets','user_addresses','booking_waitlist','shop_reports','shop_appeals')")) {
            assertThat(r.next()).isTrue(); assertThat(r.getInt(1)).isEqualTo(5);
        }
        try(Connection c=DriverManager.getConnection(POSTGRES.getJdbcUrl(),POSTGRES.getUsername(),POSTGRES.getPassword());
            Statement s=c.createStatement(); ResultSet r=s.executeQuery("select column_name from information_schema.columns where table_schema='public' and table_name='user_profiles' and column_name='grooming_preferences'")) {
            assertThat(r.next()).isTrue();
        }
    }
}
