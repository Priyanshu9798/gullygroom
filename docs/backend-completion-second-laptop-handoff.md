# BE.1A/BE.1B second-laptop runtime and test handoff

**Status: blocked in the current Codex environment.** User PowerShell reports Docker Desktop/WSL2 running, but Codex receives Docker named-pipe permission denied. Host memory is 5.86 GiB total with 0.64 GiB available; Docker reports a 2.767 GiB allocation in the user's shell. Port 8080 belongs to unrelated `httpd` PID 5116. A temporary bind to 127.0.0.1:8081 succeeded. Do not terminate httpd or retry heavy startup here. This document is instructions for a separate machine, not evidence that the backend started.

## 1. Repository checkpoint and transfer

The reviewed source baseline is `feature/phase-10-frontend-design-system` at `cd20e3183fbcb1084a9ff5ec2a938c2f76258eb7`. The BE.3-BE.7 source, tests, migrations and records are prepared for the dedicated `checkpoint/be3-be7-backend-handoff` Git branch. Use that branch for second-laptop synchronization **only after its public push receives separate approval**. The existing transfer ZIP remains a local backup, not an additional source of changes to apply over the checkpoint.

After the approved push, fetch and check out the checkpoint branch on the second laptop. Confirm `git branch --show-current`, `git rev-parse HEAD`, and `git status --short`; compare the HEAD with the checkpoint hash reported at publication before testing. Do not use the earlier frontend baseline alone or apply the backup archive over the branch. Preserve the excluded local Catalyst configuration, chair GLB, root lockfile and prototype; do not copy credentials, `.env`, dumps, logs or generated artifacts. If the checkpoint has not been published, stop and request the approved transfer route. BE.3-BE.7 acceptance remains pending, BE.8 has not started, and Android work is deferred.

## 2. Machine and isolation gate

Install Java 21, Docker Desktop with working WSL2 engine and Git. The Maven wrapper is `gullygroom_backend/mvnw.cmd`; use it rather than installing a second Maven. Have enough **free host RAM for one JVM plus isolated PostgreSQL and Redis** after Docker is started, enough disk for container images and Maven dependencies, and access to Docker from the same shell that runs tests. Confirm `docker info`, `docker ps`, and free host memory first. Stop if Docker access fails, free RAM is still under 2 GiB, swap is thrashing, or the needed loopback ports are occupied. Run one heavy step at a time. The thresholds are conservative run gates for this handoff, not measured project requirements or a hosting sizing claim.

Do not use the repository's persistent Compose volume as a disposable test database. Do not import real customer data or point `DB_URL`/Redis/provider variables at Neon, hosted Redis, Razorpay, Catalyst, Cloudinary, Stratus, email or SMS services. Start a fresh PowerShell and inspect **variable names without printing secret values**; remove inherited provider/production variables before proceeding. Use the `dev` profile, synthetic accounts, local-only PostgreSQL/Redis and existing non-sending dev adapters. Keep `BOOKING_EMAIL_ENABLED=false` and `BOOKING_TEST_REFUNDS=false`.

## 3. Disposable local dependencies and backend startup

From the repository root in a new PowerShell, after the gate above passes:

```powershell
$env:SPRING_PROFILES_ACTIVE = 'dev'
$env:SERVER_PORT = '8081'
$env:DB_URL = 'jdbc:postgresql://127.0.0.1:15432/gullygroom_be_verify'
$env:DB_USERNAME = 'gg_verify'
$env:DB_PASSWORD = -join ((48..57) + (65..90) | Get-Random -Count 24 | ForEach-Object { [char]$_ })
$env:REDIS_HOST = '127.0.0.1'
$env:REDIS_PORT = '16379'
$env:BOOKING_EMAIL_ENABLED = 'false'
$env:BOOKING_TEST_REFUNDS = 'false'
docker run -d --rm --name gg-be-verify-postgres -p 127.0.0.1:15432:5432 -e POSTGRES_DB=gullygroom_be_verify -e POSTGRES_USER=gg_verify -e POSTGRES_PASSWORD postgres:17.12-alpine
docker run -d --rm --name gg-be-verify-redis -p 127.0.0.1:16379:6379 redis:7.4.12-alpine
docker ps --filter name=gg-be-verify
```

These containers have no mounted database or Redis volume, use non-default loopback ports and are disposable on removal. Do not run the commands if a container with either name already exists; investigate ownership first. Wait for PostgreSQL readiness and Redis `PONG` through container-local checks, without printing passwords or connection strings containing credentials. Check that Docker image tags are available locally or obtain them only through an authorized normal development download. Confirm all resolved runtime DB/Redis hosts remain loopback before launching the JVM. If application configuration requires another provider or secret, stop and record the unresolved requirement; do not substitute a hosted endpoint.

```powershell
Set-Location .\gullygroom_backend
.\mvnw.cmd -DskipTests compile
.\mvnw.cmd spring-boot:run
```

Run the backend in the foreground, one JVM only. Record start time, resolved `dev` profile, Flyway migration result/count, Hikari and Redis initialization, scheduled-job initialization, actual 8081 binding and any sanitized error. In a second shell, request `http://127.0.0.1:8081/actuator/health`, `/actuator/health/liveness`, `/actuator/health/readiness` and `/api/v1/status`; record status/body without cookies or tokens. Stop the JVM gracefully before running integration tests. Then `docker stop gg-be-verify-postgres gg-be-verify-redis`; `--rm` removes them. Check that no test data or volumes remain. Never use `docker compose down -v` against an existing project or remove unrelated containers.

## 4. Pending test sequence and evidence ledger

Start with the [test coverage ledger](backend-completion-test-coverage.csv) and [205-route inventory](backend-completion-api-inventory.csv). After a clean compile and startup, run a **small focused smoke class**, then sequential auth/session, current-role/Customer A/B/Owner A/B authorization, salon lifecycle, booking availability/state/concurrency, payment/webhook/refund REVIEW/settlement, offers/favourites, inbox recipient/worker, private media, migration and restore suites. Use the existing classes listed in the ledger; select one class per Maven invocation and stop if memory or Docker degrades. Testcontainers can create additional containers: stop the running backend and disposable dependency containers first when the selected test manages its own dependencies. Do not run `clean verify` and the backend simultaneously. Keep all external adapters capture-only or mocked; no live payment/refund/email/SMS/storage action.

The current laptop's [Part 1 preflight](backend-completion-part1-low-memory-verification.md) stopped at 0.35 GiB available RAM. For the first independent unit-test slice on a capable machine, inspect and run sequentially: `BusinessHoursValidatorTest`, `PricingEngineTest`, `VisitPageLimitTest`, `VisitLimitsTest`, and `DocumentPdfValidatorTest`. These are source-screened candidates, not new passing evidence. From `gullygroom_backend`, use `mvnw.cmd -Dtest=BusinessHoursValidatorTest test` for one class, record its result and memory, then proceed to the next class only if safe. Maven still compiles test sources before running the selected class. Do not skip assertions or security checks to reduce memory use.

For real HTTP acceptance, use only the local running backend and synthetic role fixtures. Start with `/api/v1/status` and protected-route 401/403 checks, then account, customer, owner, staff and admin journeys. Record method, exact route, expected and actual status, synthetic fixture, role, database side effect, and test ID. Include negative tenant isolation and a former-STAFF/current-CUSTOMER notification case; do not repair code as part of verification without a separately authorized implementation step. Distinguish unit, MockMvc, Testcontainers, actual server HTTP and any future hosted acceptance. Count **unique passing test methods** separately from repeated successful executions and record failures. Prior Phase 08/09 focused passes are historical; this handoff adds zero new passes.

## 5. Register and closure rules

The [master register](gullygroom-master-outstanding-work.md) and [CSV](gullygroom-master-outstanding-work.csv) currently have **62 unresolved items and 33 production blockers**. GG-OUT-055 covers startup/health, GG-OUT-062 complete route regression, GG-OUT-056 notification recipient authorization, GG-OUT-057â€“061 offer/OTP/template/financial/delivery gaps. GG-OUT-008â€“010 preserve booking and financial acceptance; GG-OUT-022â€“036 preserve performance and resource measurements; GG-OUT-053/054 preserve booking policy and connected UX. Preserve all entries and statuses until actual acceptance evidence supports a specific update. No source inspection, working Docker engine, passing health probe alone or Git checkpoint establishes production readiness. Hosted financial, ingress/WAF, CI, backups/recovery, observability/alerts, browser and asset-rights gates remain separate. Phase 10H remains deferred.

## BE.5 source transfer and sequential acceptance

Use the approved checkpoint branch, which includes the reviewed BE.3, BE.4 and BE.5 files; confirm its exact HEAD before testing. Provision a synthetic, independent 32-byte Base64 `STAFF_INVITATION_ENCRYPTION_KEY_BASE64` for the disposable environment and the existing test HMAC secret. Never copy real provider credentials or hosted data. With adequate RAM and Docker permissions, run V52â€“V56 in order against disposable PostgreSQL, including synthetic pre-V55 pending membership/public, accepted, revoked and expired rows. Then compile and run the 24 named BE.5 backend methods and 2 frontend tests in [the prepared ledger](backend-completion-be5-prepared-tests.csv) sequentially with disposable Redis and capture-only email. Include negative public-route HTTP, role-change/verified-email, cooldown, five-attempt, concurrent resend/accept, claim/lease, expiry/suppression, retry/REVIEW and cleanup checks. Run frontend unit/build checks and desktop/mobile owner and staff invitation journeys separately. Record exact unique methods, repeated executions, migration results, HTTP mappings, provider calls and resource peaks. No test has run for BE.5 on the current laptop. Provider delivery and key rotation need their own safe acceptance evidence; no production readiness follows from local success.

## BE.3 verification addendum

BE.3 source and tests are prepared in the checkpoint, with acceptance still pending. Run `BookingNotificationPolicyTest`, `GullyGroomEmailTemplatesTest`, `BookingEmailTemplatesTest`, then the two new named `OperationsTest` methods in [prepared tests](backend-completion-be3-prepared-tests.csv). Verify Flyway V52 against fresh disposable PostgreSQL before a Spring context or HTTP claim. No BE.3 method has passing evidence on this laptop. Confirm the published checkpoint hash before testing; Catalyst, GLB, prototype, root lockfile and secrets are excluded.

## BE.4 verification addendum

After V52, apply V53 and V54 to disposable PostgreSQL and inspect default-off consent, publication triggers, unique campaign/recipient keys and rollback. Run the nine BE.4 OperationsTest methods in backend-completion-be4-prepared-tests.csv sequentially with capture-only email. Run the six frontend cases after backend compilation. Exercise Customer A/B preference and inbox isolation, owner draft and administrator activation, future/paused/expired offer behavior, consent changes, GET-only scanner preview, CSRF-protected POST unsubscribe and offer navigation through local HTTP. Keep PROMOTIONAL_EMAIL_ENABLED=false except controlled mock-provider tests. Inspect batch query plans and backlog before hosted enablement. No BE.4 build, test, migration, browser or provider call ran on this laptop; checkpoint source still requires acceptance.

## BE.6 source transfer and verification addendum

After V52â€“V56, migrate disposable PostgreSQL through V57. Run the 15 named BE.6 backend and 2 frontend methods in [the ledger](backend-completion-be6-prepared-tests.csv); several backend methods extend existing BE.3 test classes, so count unique identities across ledgers before reporting a combined number. Add missing integration cases for payment expiry/race, provider failure, refund worker interruption, settlement reversal and digest concurrency and late changes, dispute authorization, and administrator alert delivery before claiming BE.6 completion. Use mocked Razorpay and capture-only email, then actual local HTTP roles: Customer A/B, Owner A/B, STAFF and allowlisted MFA ADMIN. Confirm stable receipt deduplication across verify/webhook/reconciliation and that no financial amount reaches STAFF. Measure digest query plan, queue age, bounded backlog and provider acceptance/unknown-delivery behavior. Keep hosted financial acceptance separate. This laptop ran zero BE.6 builds, migrations or tests.

## BE.7 source transfer and sequential acceptance addendum

The checkpoint includes the reviewed V58 migration, FinancialIncidentWorker, incident API, notification policy/template/worker, monitoring and BE.7 documents alongside BE.3-BE.6 source. Confirm the published checkpoint HEAD before testing. No BE.7 migration, build, test or provider call ran on this laptop. Run V58 after V57 against disposable PostgreSQL. The BE.7 ledger distinguishes written JUnit methods from still-missing integration and actual server HTTP journeys. Run one class or journey at a time with mocked financial providers and capture-only email. Verify the 15-minute latest-DONE grace, captured payment, positive stored salon amount, pending refund/open dispute suppression, duplicate scans, bounded fanout, fresh MFA, same-payment resolution and actor audit. Test uncertain sends and expired leases for both financial inbox and digest: REVIEW must not be resent automatically. Measure queue age and alert fanout before enabling provider email. REVIEW release is deferred pending a separate provider/operator reconciliation procedure. Preserve 62 unresolved items and 33 production blockers until actual evidence permits a targeted change.

### BE.7 preparation update

The [current ledger](backend-completion-be7-prepared-tests.csv) records 11 new unique JUnit methods are written and unexecuted, and one existing monitoring method was updated. BE7-04/05/06 and BE7-09/10/11 have Testcontainers-backed methods; BE7-07 is a MockMvc role check; BE7-08 has controller unit checks; BE7-12 has monitoring unit assertions; BE7-13 has a lease-restart simulation. A real provider-accepted-before-acknowledgement process crash, full HTTP JWT/allowlist/MFA authorization and same-payment database audit, V58 fresh/populated-upgrade migrations, provider lookup, and hosted quota/alert behavior remain **unprepared or unexecuted** as specified in each ledger row. Run the existing named methods sequentially, not as one large suite, after resource preflight. Inspect [the REVIEW runbook](backend-completion-be7-email-review-runbook.md) before any operator action; no REVIEW release endpoint exists. The next roadmap phase is [BE.8 regression and local HTTP verification](backend-completion-be8-scope.md), planning only. BE.6 and BE.7 remain PARTIAL.

## PV.7 second-laptop acceptance addendum

PV.7 source is prepared and unexecuted. Run the four PV.7 written tests and four final source written tests in [the PV ledger](preverification-feature-test-ledger.csv) sequentially, then add the missing multi-salon price sort/null/tie/duplicate/rated matrix and clock-controlled open-now midnight, split-break, holiday, timezone and missing-hours cases. Verify Customer A/B public equality, inactive salon/service/staff exclusion, zero/custom price, matching/general distinction, exact inclusive boundaries, empty and beyond-end totals, malformed numeric HTTP behavior and no slot-availability promise. Seed disposable 100/1,000-salon fixtures and capture `EXPLAIN (ANALYZE, BUFFERS)`, logged SQL counts and repeated latency distributions before considering an index. No runtime performance result is claimed on this laptop.

Near-me remains blocked: inspect customer coordinates provenance and authorization, plus application, nginx and hosting URL-query logs and retention before precise browser coordinates are sent. The observed `nginx-zoho.conf` access log is not redacted. The customer-safe quote and appointment response projection is source-prepared. Before acceptance, run `PVF-01` and the customer/owner/staff HTTP matrix for `/quote`, `/slots`, `/group`, `/visits`, payment and refund journeys; compare Android DTO deserialization against the reviewed `c3288aa` commit. A confirmed consumer dependency requires explicit versioned migration. Run PVF monitoring unit and fault-injection cases, distinguishing handled request status from durable financial outcomes. PV.5 sitemap/crawler/host gates, BE.3-BE.7 acceptance and BE.8 local regression remain open. Preserve the 62 register entries and 33 production blockers.
