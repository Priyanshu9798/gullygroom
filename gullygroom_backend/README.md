# GullyGroom Backend

Production-oriented Java 21 / Spring Boot modular monolith backend for **GullyGroom**, a multi-vendor salon and barber appointment booking platform.

> **Scope:** This directory currently implements **Module 01: Backend Foundation** (core configuration, PostgreSQL + Flyway baseline, Redis connectivity, RFC 9457 error handling, correlation IDs, deny-by-default security, notification SPIs, Docker Compose, production Dockerfile, and automated tests). Business modules (auth, shops, booking engine, payments, etc.) will be implemented in subsequent modules.

---

## Technology Stack

- **Java:** 21 LTS
- **Framework:** Spring Boot `4.2.0` (Spring Web MVC, Spring Security, Spring Data JPA, Spring Data Redis, Spring Boot Actuator, Bean Validation)
- **Database:** PostgreSQL 17 (`postgres:17.12-alpine` in local Docker / Testcontainers) + Flyway (`flyway-database-postgresql`)
- **Cache / Ephemeral State:** Redis 7.4 (`redis:7.4.12-alpine`)
- **API Docs:** `springdoc-openapi-starter-webmvc-ui` `3.2.1` (OpenAPI 3 + Swagger UI; disabled in `prod`)
- **Build Tool:** Maven 3.9.11 via Maven Wrapper (`./mvnw` / `.\mvnw.cmd`)
- **Testing:** JUnit 5, Mockito, Spring MockMvc, Testcontainers (PostgreSQL & Redis)

---

## Architecture

GullyGroom uses a **package-by-feature modular monolith** under `com.gullygroom`:

### Implemented in Module 01
- `com.gullygroom.common.api` — `ApiStatusController` (`/api/v1/status`), `SystemStatusService`, `PageResponse<T>`
- `com.gullygroom.common.exception` — `GlobalExceptionHandler` (`@RestControllerAdvice` with RFC 9457 `ProblemDetail`), `ErrorCode`, domain exceptions
- `com.gullygroom.common.persistence` — `AppMetadata` entity & `AppMetadataRepository`
- `com.gullygroom.common.web` — `CorrelationIdFilter` (`X-Correlation-Id` + SLF4J `MDC`)
- `com.gullygroom.config` — `AppProperties`, `CorsProperties`, `ClockConfig`, `JpaConfig`, `OpenApiConfig`, `RedisConfig`, `ProductionEnvironmentValidator`
- `com.gullygroom.security` — `SecurityConfig`, `ProblemDetailAuthenticationEntryPoint`, `ProblemDetailAccessDeniedHandler`
- `com.gullygroom.notification` — Provider-independent `EmailSender` and `SmsSender` SPIs with non-sending dev/test adapters

### Planned Feature Modules (Module 02+)
`auth`, `user`, `shop`, `staff`, `chair`, `catalog`, `media`, `search`, `availability`, `booking`, `queue`, `payment`, `coupon`, `review`, `favourite`, `notification`, `analytics`, `admin`, `support`.

---

## Prerequisites

- **Java 21 LTS** (e.g., Azul Zulu 21, Eclipse Temurin 21) with `JAVA_HOME` configured
- **Docker** and **Docker Compose** (for local PostgreSQL/Redis and Testcontainers)

---

## Environment Configuration

Copy `.env.example` to `.env` for local development (never commit `.env`):

| Variable | Description | Dev Default | Prod Required |
|---|---|---|---|
| `SPRING_PROFILES_ACTIVE` | Active profile (`dev`, `test`, `prod`) | `dev` | Yes (`prod`) |
| `SERVER_PORT` | HTTP server port | `8080` | Yes |
| `DB_URL` | PostgreSQL JDBC URL | `jdbc:postgresql://localhost:5432/gullygroom` | Yes |
| `DB_USERNAME` | PostgreSQL username | `gullygroom` | Yes |
| `DB_PASSWORD` | PostgreSQL password | `gullygroom_dev_password` | Yes |
| `REDIS_HOST` | Redis hostname | `localhost` | Yes |
| `REDIS_PORT` | Redis port | `6379` | Yes |
| `REDIS_PASSWORD` | Redis password | _(empty)_ | Yes |
| `CORS_ALLOWED_ORIGINS` | Comma-separated allowed origins | `http://localhost:3000` | Yes (no `*`) |
| `SWAGGER_ENABLED` | Enable OpenAPI & Swagger UI | `true` | `false` |
| `LOG_LEVEL_APP` | Application log level | `DEBUG` (dev) / `INFO` (prod) | Optional |
| `LOG_LEVEL_SQL` | Hibernate SQL log level | `WARN` | Optional |

Production startup fails fast via `ProductionEnvironmentValidator` and unresolved property placeholders if mandatory configuration is missing or insecure (such as wildcard CORS `*`).

---

## Docker Compose (Local PostgreSQL & Redis)

From `gullygroom_backend/`:

```powershell
# Start PostgreSQL and Redis in the background
docker compose up -d

# Check container status and health checks
docker compose ps

# Inspect logs
docker compose logs -f postgres
docker compose logs -f redis

# Stop containers (preserving PostgreSQL data volume)
docker compose down

# Stop containers and remove persistent volumes (destructive)
docker compose down -v
```

Both services bind strictly to `127.0.0.1` (`5432` and `6379`) on a dedicated `gullygroom-net` bridge network.

---

## Build & Run Locally

### Linux / macOS
```bash
./mvnw clean package
./mvnw spring-boot:run
```

### Windows PowerShell
```powershell
.\mvnw.cmd clean package
.\mvnw.cmd spring-boot:run
```

### Executable JAR Alternative (Non-Docker Deployment)
```bash
./mvnw clean package -DskipTests
java -jar target/gullygroom-backend-0.1.0-SNAPSHOT.jar --spring.profiles.active=prod
```

---

## Endpoints

| Endpoint | Auth | Purpose |
|---|---|---|
| `GET /api/v1/status` | Public | API version, schema baseline, UTC timestamp, correlation ID |
| `GET /actuator/health` | Public | Overall health status (`show-details: never` in prod) |
| `GET /actuator/health/liveness` | Public | Kubernetes/AppSail liveness probe |
| `GET /actuator/health/readiness` | Public | Readiness probe (`readinessState` + PostgreSQL `db`) |
| `GET /swagger-ui.html` | Public in `dev` only | Interactive Swagger UI (disabled in `prod`) |
| `GET /v3/api-docs` | Public in `dev` only | OpenAPI 3 JSON specification (disabled in `prod`) |

All other endpoints return `401 Unauthorized` with an RFC 9457 `ProblemDetail` body.

---

## Testing

```powershell
# Run all unit and Testcontainers integration tests
.\mvnw.cmd clean verify
```

Integration tests require a running Docker daemon so Testcontainers can launch `postgres:17.12-alpine` and `redis:7.4.12-alpine`. H2 is never substituted for PostgreSQL.

---

## Hosting Notes (Zoho Catalyst AppSail)

A multi-stage, non-root `Dockerfile` is included in `gullygroom_backend/`. Before deploying to Zoho Catalyst AppSail, verify:
1. Container runtime vs. executable JAR support and Java 21 availability.
2. Expected listening port variable (`SERVER_PORT` vs. platform-injected `PORT` / `X_ZOHO_CATALYST_LISTEN_PORT`).
3. Outbound VPC/TLS connectivity to external managed PostgreSQL and Redis.
4. Container memory/CPU limits (the Dockerfile sets `-XX:MaxRAMPercentage=75.0`).
5. Termination grace period aligned with `spring.lifecycle.timeout-per-shutdown-phase=30s`.

---

## Known Limitations (Module 01)

- No authentication filter or user accounts yet (implemented in Module 02).
- `LoggingEmailSender` and `LoggingSmsSender` are non-sending development adapters.
- Business domain tables, booking engine, and payment processing are intentionally deferred to future modules.

---

## Future Module Roadmap

1. **Module 02:** Authentication, JWT + refresh tokens, email/SMS verification, user profiles.
2. **Module 03:** Salon onboarding, admin approval workflow, multi-image media storage, service catalog.
3. **Module 04:** Staff, chairs, working hours, holidays/blocks, real-time availability engine.
4. **Module 05:** Transactional booking engine (PostgreSQL exclusion constraints, idempotency, walk-ins, check-in).
5. **Module 06:** Payments, refunds, coupons, reviews, favorites, notifications, analytics, and support.
