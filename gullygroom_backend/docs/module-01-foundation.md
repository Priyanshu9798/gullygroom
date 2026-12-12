# GullyGroom — Module 01: Backend Foundation

## 1. What Was Implemented

Module 01 establishes a production-oriented Spring Boot `4.2.0` / Java `21` LTS modular monolith foundation inside `gullygroom_backend/` without prematurely implementing business modules or modifying `gullygroom_frontend/`:

- Maven Wrapper (`mvnw`, `mvnw.cmd`, `.mvn/wrapper/maven-wrapper.properties`) and `pom.xml` with verified Spring Boot `4.2.0` and `springdoc-openapi-starter-webmvc-ui:3.2.1` dependencies.
- Multi-profile YAML configuration (`application.yml`, `application-dev.yml`, `application-test.yml`, `application-prod.yml`) plus `.env.example` and fail-fast production validation (`ProductionEnvironmentValidator`).
- PostgreSQL persistence baseline via Spring Data JPA + Hibernate (`ddl-auto: validate`) and Flyway (`V1__foundation_schema.sql`, `AppMetadata`, `AppMetadataRepository`).
- Redis connectivity (`RedisConfig` with `StringRedisTemplate` and fail-fast timeouts).
- Versioned API foundation (`/api/v1/status`), pagination envelope (`PageResponse<T>`), UTC `Clock` (`ClockConfig`), and JPA UTC auditing (`JpaConfig`).
- Request correlation ID filter (`CorrelationIdFilter`) with log-injection sanitization, SLF4J `MDC`, and `X-Correlation-Id` response headers.
- Centralized RFC 9457 `ProblemDetail` exception handling (`GlobalExceptionHandler`, `ErrorCode`, `GullyGroomException` hierarchy).
- Deny-by-default stateless Spring Security (`SecurityConfig`) with environment-driven CORS and `ProblemDetail` 401/403 handlers.
- Provider-independent notification SPIs (`EmailSender`, `SmsSender`) with non-sending dev/test adapters (`LoggingEmailSender`, `LoggingSmsSender`).
- Local `docker-compose.yml` (`postgres:17.12-alpine`, `redis:7.4.12-alpine`) and multi-stage non-root `Dockerfile`.
- Automated unit, `@WebMvcTest` slice, and Testcontainers integration test suites.

---

## 2. Technology Selection & Dependency Rationale

| Technology | Version | Why Selected |
|---|---|---|
| **Java 21 LTS** | 21 | Long-term support, virtual threads (`spring.threads.virtual.enabled=true`), records, pattern matching. |
| **Spring Boot** | 4.2.0 | Current GA release (Nov 2026) with Java 21 baseline, Spring Framework 7, native RFC 9457 `ProblemDetail`, structured logging, and OSS support through Dec 2027. |
| **PostgreSQL** | 17.12-alpine | Authoritative relational store with `TIMESTAMPTZ`, ACID transactions, and GiST exclusion constraints (`EXCLUDE USING gist`) for future overlap prevention. |
| **Flyway** | 12.11.0 (managed) | Deterministic, version-controlled SQL migrations; avoids dangerous `ddl-auto=update` in production. |
| **Spring Data Redis** | 4.2.0 (managed) | Ephemeral TTL storage for OTPs, rate limiting, temporary slot holds, and read-through caching. |
| **Springdoc OpenAPI** | 3.2.1 | Official Spring Boot 4 / Spring Framework 7 compatible OpenAPI 3 + Swagger UI generator. |
| **Testcontainers** | 2.0.5 (managed) | Runs integration tests against real PostgreSQL and Redis containers instead of H2. |
| **Lombok** | 1.18.48 (managed) | Used minimally (`@Getter` on `AppMetadata` / `GullyGroomException`); avoided `@Data` on JPA entities to prevent `equals`/`hashCode` and lazy-loading bugs. |

---

## 3. Class Responsibilities

- `GullyGroomApplication`: Spring Boot entry point with `@ConfigurationPropertiesScan`.
- `AppProperties` / `CorsProperties`: Typed, Jakarta-validated `@ConfigurationProperties` records for `app.*` and `app.cors.*`.
- `ClockConfig` / `JpaConfig`: Canonical UTC `Clock` and `DateTimeProvider` for consistent UTC timestamps.
- `ProductionEnvironmentValidator`: `@Profile("prod")` startup guard failing fast on missing DB/Redis credentials or wildcard CORS (`*`).
- `RedisConfig`: Configures `StringRedisTemplate` over Lettuce `RedisConnectionFactory`.
- `OpenApiConfig`: Configures OpenAPI 3 metadata and documents future `bearerAuth` JWT scheme.
- `CorrelationIdFilter`: Highest-precedence servlet filter validating/generating `X-Correlation-Id`, binding `MDC`, and echoing response headers.
- `AppMetadata` / `AppMetadataRepository`: Minimal JPA entity and repository verifying Flyway + Hibernate `validate` against PostgreSQL.
- `ApiStatusController` / `SystemStatusService` / `ApiStatusResponse`: Thin REST controller delegating to service layer for `GET /api/v1/status`.
- `PageResponse<T>`: Standard pagination wrapper (`items`, `page`, `size`, `totalElements`, `totalPages`, `hasNext`).
- `GlobalExceptionHandler` / `ErrorCode` / `FieldValidationError`: Centralized `@RestControllerAdvice` producing RFC 9457 `ProblemDetail` payloads without leaking internal stack traces or SQL.
- `SecurityConfig` / `ProblemDetailAuthenticationEntryPoint` / `ProblemDetailAccessDeniedHandler`: Stateless deny-by-default security, environment-driven CORS, and uniform 401/403 JSON responses.
- `EmailSender` / `SmsSender` / `LoggingEmailSender` / `LoggingSmsSender`: Provider-independent notification SPIs ready for Brevo/Resend/ZeptoMail/SES and MSG91/Fast2SMS/Twilio/2Factor in Module 02.

---

## 4. Configuration & Security Decisions

1. **Deny-by-default Security:** `anyRequest().authenticated()` is enforced globally. Only `GET /api/v1/status` and `GET /actuator/health{,/liveness,/readiness}` are public. Swagger (`/swagger-ui/**`, `/v3/api-docs/**`) is permitted only when `springdoc.api-docs.enabled=true` (enabled in `dev`, disabled in `prod`).
2. **CSRF Strategy for Module 02:** CSRF is currently disabled because Module 01 has only stateless `GET` public endpoints. When Module 02 implements authentication:
   - If using `Authorization: Bearer <jwt>` headers exclusively, CSRF remains disabled.
   - If using HTTP-only cookies (as currently used by `gullygroom_frontend` `credentials: "include"`), CSRF protection (double-submit token or `SameSite=Lax/Strict` + Origin validation) **must** be enabled on state-changing and refresh endpoints.
3. **Production Fail-Fast:** `application-prod.yml` omits defaults for `SERVER_PORT`, `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `REDIS_HOST`, `REDIS_PORT`, `REDIS_PASSWORD`, and `CORS_ALLOWED_ORIGINS`, and `ProductionEnvironmentValidator` rejects wildcard CORS or non-PostgreSQL JDBC URLs.
4. **Actuator Hardening:** Only `health` is exposed over HTTP (`show-details: never` in `prod`). `liveness` includes `livenessState`; `readiness` includes `readinessState,db`.
5. **Sensitive Data Protection:** `GlobalExceptionHandler` logs unhandled exceptions server-side with `correlationId` and returns generic safe `ProblemDetail` messages to clients. Development notification adapters never log OTPs, phone numbers, or message bodies.

---

## 5. Database Migration & Planned Conventions

`V1__foundation_schema.sql` creates `app_metadata` with `BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY`, `TIMESTAMPTZ` UTC timestamps, and an explicit unique constraint `uq_app_metadata_key`.

Planned conventions for Module 02+:
- **Primary keys:** `BIGINT GENERATED ALWAYS AS IDENTITY` for internal joins; `UUID` for external/idempotency references where appropriate.
- **Timestamps:** Always `TIMESTAMPTZ` in UTC (`spring.jpa.properties.hibernate.jdbc.time_zone=UTC`).
- **Money:** `BIGINT` minor units (paise; `1 INR = 100 paise`). Never `FLOAT` or `DOUBLE`.
- **Deletions:** Soft-delete / explicit status enums with `ON DELETE RESTRICT` on booking and financial foreign keys.
- **Future Booking Architecture Invariants:**
  - Both staff availability and chair availability must be checked.
  - Service duration + shop cleanup buffer (`occupied_end`) must be reserved together.
  - Shop hours, staff shifts, breaks, leaves, and holidays must be respected.
  - Overlapping active reservations must be prevented at the database level (evaluating PostgreSQL `EXCLUDE USING gist` on `tstzrange(start_at, occupied_end, '[)')`).
  - Booking creation, rescheduling, and payment confirmation must be transactional and idempotent (`Idempotency-Key`), with server-side price calculation and explicit state-machine transitions.
  - Temporary slot holds must have an explicit database expiry lifecycle; Redis TTL must not be the sole mechanism for releasing durable reservations.

---

## 6. Redis Behavior When Unavailable

- **Authoritative data:** PostgreSQL remains the sole source of truth for confirmed bookings, users, and financial records.
- **Graceful degradation:** Future read-only discovery/search caching will catch Redis connectivity errors and fall back to PostgreSQL.
- **Fail-closed security:** OTP verification and rate-limiting in production will fail closed rather than bypassing security checks if Redis is unreachable.
- **Readiness probe:** `readiness` intentionally checks `readinessState,db` so transient Redis restarts do not take down non-Redis endpoints behind a load balancer.

---

## 7. Testing Strategy & Actual Test Results

### Strategy
- **Unit & `@WebMvcTest` Slice Tests:** Validate `GlobalExceptionHandler`, `CorrelationIdFilter` sanitization, `ProductionEnvironmentValidator` fail-fast rules, and RFC 9457 `ProblemDetail` payloads.
- **Testcontainers Integration Tests:** Verify real PostgreSQL 17.12 startup, Flyway migration execution, Hibernate `ddl-auto=validate`, Redis 7.4.12 connectivity, public/restricted endpoints, CORS, and Swagger production restriction.

### Actual Observed Execution Results (Dec 12, 2026)

1. **Unit & WebMvc Slice Run (`.\mvnw.cmd test -Dtest="GlobalExceptionHandlerTest,ProductionEnvironmentValidatorTest"`):**
   - `GlobalExceptionHandlerTest`: **6 tests run, 0 failures, 0 errors, 0 skipped** (4.847 s).
   - `ProductionEnvironmentValidatorTest`: **2 tests run, 0 failures, 0 errors, 0 skipped** (0.113 s).
   - **Total:** 8/8 passed (`BUILD SUCCESS`, 8.172 s).
2. **Executable JAR Packaging (`.\mvnw.cmd package -DskipTests`):**
   - Compiled 32 main Java files + 5 test Java files (`release 21`) and repackaged `target/gullygroom-backend-0.1.0-SNAPSHOT.jar` (`BUILD SUCCESS`, 6.605 s).
3. **Full Suite with Testcontainers (`.\mvnw.cmd clean verify`):**
   - Compiled cleanly, 8 unit/slice tests passed.
   - `PostgresIntegrationTest`, `RedisIntegrationTest`, and `SwaggerProductionDisabledTest` failed during container initialization (`ContainerFetchException` / `Could not find a valid Docker environment`) because Docker Desktop's WSL2 daemon (`docker-desktop`) on this host is in `Stopped` state in the non-interactive session. **These 3 integration test classes have not yet been executed against live containers on this host and must be run once Docker Desktop is running.**

---

## 8. Known Issues & Hosting Checklist

- **Local Docker Desktop WSL2 daemon:** `docker-desktop` WSL2 distribution did not remain running in the non-interactive background session, preventing Testcontainers execution on this machine until Docker Desktop is started interactively.
- **Zoho Catalyst AppSail Pre-Deployment Checklist:** Verify Java 21 / Docker support, listening port env variable (`SERVER_PORT` vs `PORT`/`X_ZOHO_CATALYST_LISTEN_PORT`), outbound TLS/VPC connectivity to external PostgreSQL & Redis, container RAM limits (`-XX:MaxRAMPercentage=75.0`), and graceful shutdown timeout alignment (30s).

---

## 9. Interview Questions & Detailed Answers

1. **Why use a modular monolith instead of microservices for GullyGroom?**
   A modular monolith gives clear domain boundaries (auth, shop, availability, booking, payment) with zero distributed-systems overhead (network latency, distributed transactions, service discovery) during early product iteration, while keeping packages decoupled enough to extract a module later if scaling demands it.
2. **Why Spring Boot 4.2.0 and Java 21 LTS?**
   Java 21 provides virtual threads, records, and long-term support. Spring Boot 4.2.0 (GA Nov 2026) is actively supported with Spring Framework 7, native RFC 9457 `ProblemDetail`, and built-in structured logging.
3. **Why `ddl-auto=validate` instead of `update` in production, and why Flyway?**
   Hibernate `update` can silently alter or fail on production schemas without rollback history. Flyway provides deterministic, versioned SQL migrations (`V1__...`), and `validate` acts as a startup safety check ensuring JPA entities match the migrated schema.
4. **Why store money in `BIGINT` paise instead of `DOUBLE` or `FLOAT`?**
   IEEE-754 floating-point types cannot represent base-10 decimals accurately (e.g., `0.1 + 0.2 != 0.3`), causing rounding drift in totals, discounts, and refunds. Minor units (`BIGINT` paise) or `NUMERIC` are exact.
5. **Why `TIMESTAMPTZ` in PostgreSQL and UTC in JVM/Jackson?**
   `TIMESTAMPTZ` stores an unambiguous instant in UTC regardless of server OS timezone, preventing DST or server-migration bugs while allowing the frontend to format times in `Asia/Kolkata`.
6. **How does `CorrelationIdFilter` protect against log forging?**
   It validates incoming `X-Correlation-Id` headers against `^[A-Za-z0-9._-]{1,64}$` and replaces any invalid or newline-containing header with a fresh `UUID`, preventing CRLF log injection.
7. **Why route Spring Security 401/403 errors through `HandlerExceptionResolver`?**
   Spring Security filters run before Spring MVC controllers. Delegating `AuthenticationEntryPoint` and `AccessDeniedHandler` to `HandlerExceptionResolver` ensures 401/403 responses pass through `@RestControllerAdvice` and return the exact same RFC 9457 `ProblemDetail` structure with `correlationId`.
8. **Why is `spring.jpa.open-in-view` set to `false`?**
   Open Session in View keeps database connections open during view/JSON serialization, causing lazy-loading N+1 queries and exhausting HikariCP pools under load. Disabling it forces explicit service-layer transaction boundaries.
9. **What happens if `CORS_ALLOWED_ORIGINS` is `*` in `prod`?**
   `ProductionEnvironmentValidator` fails startup immediately because wildcard origins combined with `allowCredentials=true` are both rejected by browsers and a security risk.
10. **Why disable `springdoc` in `application-prod.yml` AND gate it in `SecurityConfig`?**
    Defense in depth: disabling `springdoc` removes the OpenAPI endpoints at the framework level, and `SecurityConfig` omits `permitAll()` on `/v3/api-docs/**` and `/swagger-ui/**` when `apiDocsEnabled=false` so unauthorized requests are denied.
11. **Why not use `@Data` on JPA entities?**
    Lombok `@Data` generates `equals`/`hashCode` over all fields (including mutable fields and lazy `@OneToMany` associations), which breaks `Set` membership after persist and can trigger `LazyInitializationException` or infinite recursion in `toString()`.
12. **How should Redis failure affect GullyGroom?**
    PostgreSQL is the source of truth. Read-through caches degrade to PostgreSQL; security-critical OTP and rate-limiting fail closed rather than silently allowing unverified or unthrottled requests.
13. **Why shouldn't Redis TTL alone manage temporary booking slot holds?**
    If Redis evicts a key or restarts, durable booking state in PostgreSQL could drift. Slot holds must have an explicit `expires_at TIMESTAMPTZ` column in PostgreSQL, swept/checked transactionally.
14. **How will PostgreSQL prevent double-booking at the database level in Module 05?**
    By using `EXCLUDE USING gist` on `tstzrange(start_at, occupied_end, '[)')` with `btree_gist` for active bookings per `staff_id` and `chair_id`, making overlapping reservations physically impossible even under concurrent requests.
15. **Why include `occupied_end` (duration + cleanup buffer) in availability?**
    A 30-minute haircut with a 5-minute cleanup buffer occupies the stylist and chair for 35 minutes; using half-open `[start_at, occupied_end)` intervals allows back-to-back bookings right at `occupied_end`.
16. **Why use `exec java` in the `Dockerfile` `ENTRYPOINT`?**
    Without `exec`, `/bin/sh` runs as PID 1 and may not forward `SIGTERM` to the JVM, breaking Spring Boot's 30-second `server.shutdown=graceful` drain during container restarts.
17. **Why run the container as a non-root user (`gullygroom`)?**
    Least privilege: if a vulnerability is exploited inside the JVM, the attacker does not have root privileges inside the container.
18. **Why Testcontainers instead of H2 for PostgreSQL tests?**
    H2 does not support PostgreSQL-specific DDL (`GENERATED ALWAYS AS IDENTITY`, `TIMESTAMPTZ`, `EXCLUDE USING gist`, `tstzrange`), so H2 tests give false confidence and miss real migration or SQL bugs.
19. **Why define `EmailSender` and `SmsSender` SPIs in Module 01?**
    Decoupling notification contracts from concrete vendors (Brevo, Resend, MSG91, Twilio) lets Module 02 implement verification flows cleanly and swap providers via configuration without touching business logic.
20. **What CSRF considerations apply when Module 02 adds JWT authentication?**
    Stateless `Authorization: Bearer` headers are immune to CSRF because browsers do not attach them automatically. If Module 02 uses HTTP-only cookies (matching the frontend's `credentials: "include"`), CSRF tokens or strict `SameSite` + Origin checks must be enforced.
