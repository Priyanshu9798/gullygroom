# Phase 09E.2 — JVM and infrastructure performance assessment

## Decision

**PARTIAL local assessment (28 December 2026).** Static configuration, provider limits, job schedules and connection budgets were reviewed. Representative application startup, JVM/GC, Hikari, Redis, HTTP concurrency and container measurements were **not obtained**. No performance defect or safe production tuning value is established. No application, dependency, schema, Docker or hosted configuration changed. Phase 09F comparative load acceptance remains gated on a usable disposable local environment.

Starting branch `feature/phase-09-performance-optimization`, HEAD `a05202b1b3b00b4cc625be851c6600c0c64bf421`. The only pre-existing working-tree entries were untracked `gullygroom_admin/.catalyst/` and `gullygroom_admin/cli-config.json`; they were left untouched.

## Local conditions and measurement status

Python `psutil` reported 6,287,331,328 bytes usable physical memory, 747,810,816 bytes available and 1,876,422,656 bytes swap used at one sample. The earlier sample was about 0.63 GB available. Windows CIM memory access was denied; Docker API access was denied. This is too little headroom for a meaningful simultaneous backend, PostgreSQL and Redis run. No disposable containers, application process, synthetic fixtures, request samples or JFR recording were started. `jcmd -l` showed no application JVM. The local Temurin Java is 21.0.13.1; a bare `java -XshowSettings:vm -version` reported an estimated 1.46 GiB maximum heap **for that diagnostic JVM on this host**, not for the application container. No application heap, native memory, GC, RSS, startup, pool utilization, Redis commands, worker query counts, throughput or latency was measured in this phase. No before/after comparison exists. Zero unique application tests, zero successful test executions, zero repeated executions.

## Effective configuration inventory from source

| Area | Explicit source configuration | Limit of evidence |
| --- | --- | --- |
| Runtime | Maven Java 21, Spring Boot 4.2.0, embedded Tomcat 11; virtual threads enabled; graceful shutdown | Effective hosted JVM flags and thread counts unknown. Virtual threads are already present; this phase did not introduce them. |
| Generic image | Temurin 21 Alpine JRE; `UseContainerSupport`, `MaxRAMPercentage=75` | Container memory and image RSS not measured. |
| Zoho image | `start-zoho.sh` launches Java with `MaxRAM=1024m`, `MaxRAMPercentage=70`, `TieredStopAtLevel=1`; nginx runs in same container. Opt-in diagnostics add startup observer and bounded GC/safepoint logs. | Nominal heap sizing input is 716.8 MiB; actual heap and total Java+nginx RSS unknown. This path is distinct from the generic Dockerfile. Current deployed image and memory allocation unverified. |
| Database | Hikari dev 10/2, test 10/1, prod 15/2 (max/min); 5 s acquisition timeout. Flyway enabled with validation; JPA open-in-view false. | idle/max lifetime, keepalive, validation timeout and leak detection not explicitly overridden; effective library defaults and runtime meters not sampled. Direct versus Neon pooler URL unknown. |
| Redis | Spring Redis/Lettuce through `StringRedisTemplate`, 2 s connect/command timeouts; security Lua rate limiter fails closed. | Client connection count, command latency and provider billing unknown. No public backend cache. |
| Health/metrics | Actuator health exposed; readiness/liveness probes; production readiness includes db and redis. Hikari/HTTP meters exist from Phase 08D. | No production metric export, alert delivery or runtime sample in this phase. |
| Outbound HTTP | Shared Java `HttpClient` instances in email, SMS, Cloudinary, Stratus and scanner adapters; source specifies connect and request timeouts. Razorpay constructs `RestClient` per call using a simple request factory, 3 s connect/5 s read timeout. | No provider calls, connection reuse trace, active socket count or timeout tuning. Refund REVIEW policy remains unchanged. |

No explicit application `JAVA_TOOL_OPTIONS` value was found in the reviewed runtime configuration; an external environment could provide one. No effective hosted profile or connection URL was inspected. Container startup must retain Flyway and required dependency readiness; nginx port bind is not equivalent to Spring readiness.

## Scheduled work and capacity

Source schedules are fixed **delay**, so the simple frequencies below are upper bounds for an always-running idle instance, excluding execution time, disabled work, startup delay and platform sleep. They are *invocation projections*, **not measured SQL counts**. Multiple instances may each run the jobs; no universal distributed scheduler was established.

| Job | Default delay | Source behavior / resource question |
| --- | --- | --- |
| MFA replacement cleanup | 60 s | Expired challenge delete in transaction. |
| Media sweep | 300 s initial and repeat | Returns immediately if provider cleanup disabled; atomic in-process overlap guard. |
| Offer campaigns | 60 s | Expired reservation processing; bound and idle query count need measurement. |
| Refund queue | 60 s | Disabled unless `BOOKING_TEST_REFUNDS`; claims one row in a committed REVIEW transaction before provider POST. No retry of uncertain outcome. |
| Retention | 30 s | Up to 25 jobs per invocation; one claim query when idle, separate transactions per item. |
| Salon offers | 60 s | Expiration processing; runtime cost unmeasured. |
| Document purge | 10 s initial and repeat | Cleanup cadence; provider effects and query count unmeasured. |
| Document reconciliation | 15 s initial and repeat | Upload reconciliation; provider effects and query count unmeasured. |
| Visit expiry | 30 s | Expiry statement even when no eligible visits; timing is booking critical. |
| Visit notifications | 60 s | Notification work; provider activity unmeasured. |

The ten schedules imply a nominal ceiling of 19.2 invocations/minute, 1,152/hour, or 27,648/day per continuously active instance at defaults: five 60 s jobs, two 30 s jobs, one 10 s job, one 15 s job and one 300 s job. **This is a scheduling ceiling only and must not be interpreted as query volume.** Active/idle query and connection occupancy need a disposable run before any cadence change. Preserve booking expiry, notification timing, document retention and all financial claims.

## Transaction and request boundaries

Public directory reads use repeatable-read transactions. Authenticated requests retain live PostgreSQL session validation. Booking and finance use transaction and locking rules established in Phase 08. Refund provider dispatch occurs after a durable REVIEW claim, preventing blind re-POST after interruption. Request threads use the existing virtual-thread setting; neither runnable thread count nor platform-thread/carrier utilization was observed. Source inspection alone does not prove a transaction is held during any particular outbound call. Profile actual JDBC acquisition, transaction duration, lock waits and provider spans before proposing a change.

## Published provider information (retrieved 28 December 2026)

- [Catalyst AppSail resource limits](https://docs.catalyst.zoho.com/en/faq/serverless/appsail-resource-limits/) list selectable 128, 256, 512, 1024 and 2048 MB memory, 512 MB default, 100 concurrent requests/instance, up to five instances, 30 s request completion and 10 s port-listen deadline; idle scale-down is documented. These are published limits, not verified account settings. CPU entitlement was not established.
- [Neon pricing](https://neon.com/pricing) lists Free 100 CU-hours/month/project, 1 GB storage/project and 5 GB egress/project. Connection mode, active plan, pooler compatibility and project quotas were not verified. See [Neon connection pooling](https://neon.com/docs/connect/connection-pooling) before any migration of JDBC/Flyway behavior.
- [Upstash Redis pricing](https://upstash.com/pricing/redis) lists Free 250 MB, 500,000 monthly commands, 10 GB monthly bandwidth and one free DB. Account entitlement, effective command billing and RTT are unknown. A local Redis server command count is not a provider invoice count. Security counters must not compete with public-cache eviction or command quota.

Cloudinary public-photo delivery and encrypted Stratus private-document operations were not probed. Provider pricing, transfer and storage entitlement are not verified here.

## Findings and next decision

No confirmed application performance defect was reproduced. The principal **capacity risk** is the unverified combination of a nominal ~717 MiB heap target in the Zoho startup path, native JVM memory, nginx, and a 512 MiB AppSail default; if the actual service uses 512 MiB, the current heap sizing premise needs a safe measured review. This is a conditional source-derived risk, not an observed OOM. Production pool max 15 per instance also multiplies with autoscaling; it is a maximum, not measured usage. Do not change JVM, Hikari, job cadence, DB connection mode, retry or security policy on this evidence.

Next local step when host headroom and Docker access permit: run one packaged backend plus disposable PostgreSQL/Redis, capture startup-to-readiness, first/warm request, `jcmd` heap/native/thread data, GC logs or JFR, Hikari active/idle/pending/acquisition, Redis client commands/latency, and idle/active job counts; then bounded sequential/2/4-concurrent synthetic reads and booking correctness. Use the same fixture and flags for any before/after. Ask separately before adopting JVM/pool/provider/worker changes. Phase 09F can be planned but cannot claim comparative load acceptance from this phase.

## Preserved gates

Option A frontend React Query plus optimized PostgreSQL remains selected. Security Redis stays for rate limiting and SMS budgets; live sessions remain PostgreSQL-backed. Tenant and staff checks, MFA, authoritative booking availability, payment idempotency, durable refund REVIEW, media authorization and disaster-recovery rules were untouched. Phase 09E.1 browser route metrics remain blocked. Hosted ingress/WAF/DDoS, financial acceptance and administrator cleanup, comprehensive observability and alert delivery, backup automation and recovery rehearsal, provider/resource entitlement, hosted latency and production capacity acceptance remain open. Production readiness is **not** established.
