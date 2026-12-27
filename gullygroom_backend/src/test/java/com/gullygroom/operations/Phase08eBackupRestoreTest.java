package com.gullygroom.operations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gullygroom.GullyGroomApplication;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
class Phase08eBackupRestoreTest {
    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17.12-alpine");
    @Container
    static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7.4.12-alpine")
        .withExposedPorts(6379);

    @Test
    void syntheticBookingAndBalancedLedgerSurviveIsolatedCustomFormatRestore() throws Exception {
        String user = POSTGRES.getUsername();
        String password = POSTGRES.getPassword();
        String originalUrl = POSTGRES.getJdbcUrl();
        Flyway originalFlyway = Flyway.configure().dataSource(originalUrl, user, password)
            .locations("classpath:db/migration").load();
        originalFlyway.migrate();
        String version = originalFlyway.info().current().getVersion().getVersion();
        UUID visit = UUID.randomUUID();
        UUID session = UUID.randomUUID();
        try (Connection conn = DriverManager.getConnection(originalUrl, user, password);
             Statement sql = conn.createStatement()) {
            long owner = id(sql, "insert into users(email,password_hash,role,account_status,email_verified) "
                + "values('phase08e-owner@example.invalid','disabled','OWNER','ACTIVE',true) returning id");
            sql.executeUpdate("insert into refresh_sessions(id,user_id,token_family_id,token_hash,expires_at) "
                + "values('" + session + "'," + owner + ",gen_random_uuid(),'synthetic-session-hash',now()+interval '1 day')");
            long shop = id(sql, "insert into shops(public_id,owner_user_id,name,slug,shop_type,status) "
                + "values(gen_random_uuid()," + owner + ",'Recovery Fixture','phase08e-fixture','GENTS','ACTIVE') returning id");
            long staff = id(sql, "insert into shop_staff(shop_id,user_id,display_name,bookable) values("
                + shop + "," + owner + ",'Owner',true) returning id");
            long chair = id(sql, "insert into shop_chairs(shop_id,number,name,status) values("
                + shop + ",1,'Chair','ACTIVE') returning id");
            long service = id(sql, "insert into shop_services(shop_id,name,category,price,duration,buffer,status) values("
                + shop + ",'Cut','HAIR',100,60,0,'ACTIVE') returning id");
            sql.executeUpdate("insert into gg_visits(id,shop,staff,chair,service,starts,finishes,released,price,token,notes,state,deadline,source) "
                + "values('" + visit + "'," + shop + "," + staff + "," + chair + "," + service
                + ",now()+interval '2 hours',now()+interval '3 hours',now()+interval '3 hours',100,0,'','CONFIRMED',now()+interval '30 minutes','WALK_IN')");
            sql.executeUpdate("insert into visit_attempts(payment,visit,status,amount) values('pay_phase08e','"
                + visit + "','REVIEW',10000)");
            sql.executeUpdate("insert into visit_refunds(payment,visit,amount,status,reason) values('pay_phase08e','"
                + visit + "',1000,'REVIEW','synthetic recovery fixture')");
            long journal = id(sql, "insert into financial_journals(event_key,visit,payment,kind,amount_paise) values("
                + "'phase08e-capture','" + visit + "','pay_phase08e','CAPTURE',10000) returning id");
            conn.setAutoCommit(false);
            sql.executeUpdate("insert into financial_entries(journal_id,account,side,amount_paise) values("
                + journal + ",'PLATFORM_CASH','DR',10000),(" + journal + ",'SALON_PAYABLE','CR',10000)");
            conn.commit();
        }

        long backupStart = System.nanoTime();
        assertExitZero(POSTGRES.execInContainer("pg_dump", "-U", user, "-Fc", "-f",
            "/tmp/phase08e-synthetic.dump", POSTGRES.getDatabaseName()));
        long backupMillis = (System.nanoTime() - backupStart) / 1_000_000;
        var listing = POSTGRES.execInContainer("pg_restore", "--list", "/tmp/phase08e-synthetic.dump");
        assertExitZero(listing);
        assertThat(listing.getStdout()).contains("flyway_schema_history", "gg_visits", "financial_entries");
        var digest = POSTGRES.execInContainer("sha256sum", "/tmp/phase08e-synthetic.dump");
        assertExitZero(digest);
        assertThat(digest.getStdout()).matches("(?s)^[0-9a-f]{64}  /tmp/phase08e-synthetic.dump\\s*$");

        // A post-backup revocation is absent from an earlier restored snapshot.
        try (Connection conn = DriverManager.getConnection(originalUrl, user, password);
             Statement sql = conn.createStatement()) {
            sql.executeUpdate("update refresh_sessions set revoked_at=now(),revocation_reason='LOGOUT_ALL' "
                + "where id='" + session + "'");
        }

        assertExitZero(POSTGRES.execInContainer("createdb", "-U", user, "-T", "template0", "phase08e_restored"));
        long restoreStart = System.nanoTime();
        assertExitZero(POSTGRES.execInContainer("pg_restore", "-U", user, "--single-transaction",
            "--exit-on-error", "-d", "phase08e_restored", "/tmp/phase08e-synthetic.dump"));
        long restoreMillis = (System.nanoTime() - restoreStart) / 1_000_000;

        String restoredUrl = originalUrl.substring(0, originalUrl.lastIndexOf('/') + 1) + "phase08e_restored";
        Flyway restoredFlyway = Flyway.configure().dataSource(restoredUrl, user, password)
            .locations("classpath:db/migration").load();
        assertThat(restoredFlyway.validateWithResult().validationSuccessful).isTrue();
        assertThat(restoredFlyway.info().current().getVersion().getVersion()).isEqualTo(version);
        assertThat(restoredFlyway.migrate().migrationsExecuted).isZero();
        try (Connection conn = DriverManager.getConnection(restoredUrl, user, password);
             Statement sql = conn.createStatement()) {
            assertThat(count(sql, "select count(*) from users where email='phase08e-owner@example.invalid'"))
                .isEqualTo(1);
            assertThat(count(sql, "select count(*) from shops where slug='phase08e-fixture'"))
                .isEqualTo(1);
            assertThat(count(sql, "select count(*) from gg_visits where id='" + visit + "' and state='CONFIRMED'"))
                .isEqualTo(1);
            assertThat(count(sql, "select count(*) from visit_refunds where payment='pay_phase08e' and status='REVIEW'"))
                .isEqualTo(1);
            assertThat(count(sql, "select count(*) from refresh_sessions where id='" + session
                + "' and revoked_at is null")).isEqualTo(1);
            assertThat(count(sql, "select coalesce(sum(case when side='DR' then amount_paise else -amount_paise end),0) "
                + "from financial_entries where journal_id=(select id from financial_journals where event_key='phase08e-capture')"))
                .isZero();
            assertThatThrownBy(() -> sql.executeUpdate("insert into visit_attempts(payment,visit,status) "
                + "values('pay_invalid','00000000-0000-0000-0000-000000000001','REVIEW')"))
                .isInstanceOf(java.sql.SQLException.class);
        }
        try (Connection conn = DriverManager.getConnection(originalUrl, user, password);
             Statement sql = conn.createStatement()) {
            assertThat(count(sql, "select count(*) from gg_visits where id='" + visit + "'"))
                .isEqualTo(1);
            assertThat(count(sql, "select count(*) from refresh_sessions where id='" + session
                + "' and revoked_at is not null")).isEqualTo(1);
        }
        try (ConfigurableApplicationContext app = new SpringApplicationBuilder(GullyGroomApplication.class)
            .profiles("test")
            .properties("DB_URL=" + restoredUrl,
                "DB_USERNAME=" + user,
                "DB_PASSWORD=" + password,
                "REDIS_HOST=" + REDIS.getHost(),
                "REDIS_PORT=" + REDIS.getMappedPort(6379),
                "REDIS_PASSWORD=",
                "SERVER_PORT=0")
            .run()) {
            assertThat(app.getBean(JdbcTemplate.class).queryForObject(
                "select count(*) from gg_visits where id=? and state='CONFIRMED'", Long.class, visit))
                .isEqualTo(1L);
        }
        System.out.printf("PHASE08E_RESTORE postgres=17.12 schemaVersion=%s backupMs=%d restoreMs=%d syntheticVisits=1 refundReviews=1 balancedJournals=1 staleSessionResurrection=1%n",
            version, backupMillis, restoreMillis);
    }

    private static long id(Statement sql, String query) throws Exception {
        try (ResultSet rows = sql.executeQuery(query)) {
            assertThat(rows.next()).isTrue();
            return rows.getLong(1);
        }
    }

    private static long count(Statement sql, String query) throws Exception {
        try (ResultSet rows = sql.executeQuery(query)) {
            assertThat(rows.next()).isTrue();
            return rows.getLong(1);
        }
    }

    private static void assertExitZero(org.testcontainers.containers.Container.ExecResult result) {
        assertThat(result.getExitCode()).describedAs(result.getStderr()).isZero();
    }
}
