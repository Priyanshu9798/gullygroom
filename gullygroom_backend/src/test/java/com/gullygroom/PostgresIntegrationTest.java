package com.gullygroom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gullygroom.common.persistence.AppMetadata;
import com.gullygroom.common.persistence.AppMetadataRepository;
import com.gullygroom.common.web.CorrelationIdFilter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@ActiveProfiles("test")
@org.springframework.test.context.TestPropertySource(properties = "management.health.redis.enabled=false")
class PostgresIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer(Boolean.getBoolean("rc.pg18") ? "postgres:18.7-alpine" : "postgres:17.12-alpine");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AppMetadataRepository metadataRepository;

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints={0,15,16,17})
    void integratesRefundAndMediaHistory(int start) throws Exception {
        String db="upgrade"+start;
        try(var connection=postgres.createConnection("");var statement=connection.createStatement()) {
            statement.execute("create database "+db);
        }
        String url="jdbc:postgresql://"+postgres.getHost()+":"+postgres.getMappedPort(5432)+"/"+db;
        var config=org.flywaydb.core.Flyway.configure().dataSource(url,postgres.getUsername(),postgres.getPassword());
        if(start>0) assertThat(config.target(Integer.toString(start)).load().migrate().migrationsExecuted).isEqualTo(start);
        if(start==17) try(var connection=java.sql.DriverManager.getConnection(url,postgres.getUsername(),postgres.getPassword());
                var st=connection.createStatement()) {
            st.execute("insert into users(email,password_hash,role,account_status,email_verified) values('legacy@example.invalid','disabled','OWNER','ACTIVE',true)");
            st.execute("""
                insert into shops(public_id,owner_user_id,name,slug,shop_type,status,notice_minutes,advance_days)
                select gen_random_uuid(),id,'Legacy','legacy','GENTS','ACTIVE',55,9 from users where email='legacy@example.invalid'
                """);
            st.execute("insert into shop_policies(shop_id,min_advance_minutes,max_advance_days) select id,75,19 from shops where slug='legacy'");
        }
        var flyway=config.target("18").load();
        assertThat(flyway.migrate().migrationsExecuted).isEqualTo(18-start);
        flyway.validate();
        assertThat(flyway.migrate().migrationsExecuted).isZero();
        try(var connection=java.sql.DriverManager.getConnection(url,postgres.getUsername(),postgres.getPassword());
            var statement=connection.createStatement()) {
            if(start==17) {
                try(var rs=statement.executeQuery("""
                    select * from shops s join shop_policies p on p.shop_id=s.id
                    where slug='legacy' and notice_minutes=55 and advance_days=9 and min_advance_minutes=75
                    and max_advance_days=19 and booking_revision=0 and cleanup_floor=0 and allow_walk and allow_group
                    """)) {assertThat(rs.next()).isTrue();}
                for(String change : java.util.List.of("cleanup_floor=-1","cleanup_floor=121","booking_revision=null","allow_walk=null","allow_group=null"))
                    org.assertj.core.api.Assertions.assertThatThrownBy(()->statement.executeUpdate("update shops set "+change))
                        .isInstanceOf(java.sql.SQLException.class).matches(e->((java.sql.SQLException)e).getSQLState().startsWith("23"));
                assertThat(statement.executeUpdate("update shops set cleanup_floor=120 where slug='legacy'")).isOne();
            }
            statement.executeQuery("select booking_revision,allow_walk,allow_group,cleanup_floor from shops limit 0").close();
            statement.executeQuery("select retry_at,attempts,last_error from visit_refunds limit 0").close();
            statement.executeQuery("select object_key,inspections from media_assets limit 0").close();
        }
        assertThat(config.target("25").load().migrate().migrationsExecuted).isEqualTo(7);
        assertThat(config.target("27").load().migrate().migrationsExecuted).isEqualTo(2);
        var latest=config.target("latest").load();
        assertThat(latest.migrate().migrationsExecuted).isEqualTo(19);
        latest.validate();
        assertThat(latest.migrate().migrationsExecuted).isZero();
        if(start==17) try(var connection=java.sql.DriverManager.getConnection(url,postgres.getUsername(),postgres.getPassword());
                var st=connection.createStatement()) {
            assertThat(st.executeQuery("select from shops where slug='legacy' and cleanup_floor=120").next()).isTrue();
        }
    }

    @Test
    void flywayMigrationExecutedAndMetadataPersisted() {
        AppMetadata metadata = metadataRepository.findByMetaKey("schema.foundation.version")
                .orElseThrow();

        assertThat(metadata.getMetaValue()).isEqualTo("module-01");
        assertThat(metadata.getCreatedAt()).isNotNull();
        assertThat(metadata.getUpdatedAt()).isNotNull();
    }

    @Test
    void publicStatusEndpointReturnsMetadataAndCorrelationId() throws Exception {
        mockMvc.perform(get("/api/v1/status")
                        .header(CorrelationIdFilter.HEADER_NAME, "cid-test-123"))
                .andExpect(status().isOk())
                .andExpect(header().string(CorrelationIdFilter.HEADER_NAME, "cid-test-123"))
                .andExpect(jsonPath("$.service").value("GullyGroom API"))
                .andExpect(jsonPath("$.apiVersion").value("v1"))
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.schemaVersion").value("module-01"))
                .andExpect(jsonPath("$.correlationId").value("cid-test-123"))
                .andExpect(jsonPath("$.timestamp").isNotEmpty());
    }

    @Test
    void actuatorHealthAndProbesArePublicWithoutSensitiveDetails() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components").doesNotExist());

        mockMvc.perform(get("/actuator/health/liveness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        mockMvc.perform(get("/actuator/health/readiness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void unauthenticatedRequestsToRestrictedEndpointsReturnProblemDetail401() throws Exception {
        mockMvc.perform(get("/api/v1/bookings/123"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().exists(CorrelationIdFilter.HEADER_NAME))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.correlationId").isNotEmpty());

        mockMvc.perform(get("/actuator/env"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void corsAllowsConfiguredOriginAndRejectsUnknownOrigin() throws Exception {
        mockMvc.perform(options("/api/v1/status")
                        .header(HttpHeaders.ORIGIN, "http://localhost:3000")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:3000"));

        mockMvc.perform(options("/api/v1/status")
                        .header(HttpHeaders.ORIGIN, "https://untrusted.example.com")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .andExpect(status().isForbidden());
    }
}
