# Phase 09F.1 comparative backend benchmark plan

**Planning complete; execution not started.** Starting branch `feature/phase-09-performance-optimization`, HEAD `0402ef1cb5d554b67076cfd86b8b84d79c38ec40`. Only the two pre-existing untracked Catalyst paths were present. No application, container, browser or hosted service was started. No benchmark result or performance acceptance follows from this plan.

## Reuse and checkpoints

`gullygroom_backend/src/test/java/com/gullygroom/operations/Phase09aPerformanceTest.java` already provides Testcontainers PostgreSQL 17.12/Redis 7.4.12, Flyway V51, deterministic 100 then 1,000-shop fixtures, MockMvc requests, SQL log deltas, Redis command deltas, response bytes, a 4-worker read sample, and session-revocation and rated-page correctness checks. It has **one** JUnit test method; its Phase 09A six successful executions are historical, not Phase 09F.1 tests. Existing `OperationsTest` and auth/MFA integration tests cover booking, financial and isolation invariants. The Python Phase 09B.1 script models cache reuse; it is not an HTTP load generator. Actuator/Micrometer Hikari and HTTP meters and JDK `jcmd`, `jstat` and JFR are available tools in the repository/runtime, but no Phase 09F.1 trace was collected. No new harness code or dependency is justified before runtime access is restored.

| Verified commit | Use | Why |
| --- | --- | --- |
| `9fc05ac7138ec2c395b8ab8301fa0de1e9a30829` | Historical before baseline | Last Phase 08E checkpoint before rated discovery query change. |
| `76a4a85104f94214913cbedefdcdda9c10188fbd` | Historical after baseline | Contains Phase 09A rated-query optimization and fixture. |
| `0402ef1cb5d554b67076cfd86b8b84d79c38ec40` | Current reference | Phase 09E.2 assessment checkpoint; no later backend code optimization. |

All three commits exist. The Phase 09B.1 `03a0bf8c4325b19a04a12d7228ae072db213ee02` also exists but is documentation/cache-architecture assessment, with no backend cache implementation; it adds no meaningful runtime comparison. For rated-discovery comparison, use the first two commits with the **same external fixture specification and measurement protocol**. The Phase 09A test class is not present at the Phase 08E commit, so its source cannot simply be invoked there; prepare equivalent test-only harness in an isolated checkout during an approved execution phase. Do not reset this working tree or compare differently instrumented runs as controlled before/after. The current commit supplies a later reference for profiling, not a claimed third performance improvement.

## Fixture specification

Use seed `911` for any new deterministic generator and record generator revision. Reuse Phase 09A's exact deterministic SQL/data shape for the controlled rated-query comparison: 100 shops, 1,000 services, 2,000 reviews, 1,000 completed visits; then 1,000 shops, 10,000 services, 20,000 reviews, 10,000 completed visits. Keep ten no-review shops per 100, three cities, active/inactive shops, common/rare names, fixed past visits, one booking-ready shop with staff/chairs/hours, active/expired offers, and synthetic `.invalid` identities. Record the exact active/inactive and rating distribution from fixture output rather than guessing proportions. Add deterministic customer histories, owner/staff memberships and synthetic financial records only in separate workload-specific fixtures; do not change the rated-query comparator's data distribution. A 5,000-shop scale is optional after memory, disk and execution-time feasibility. No production data or database.

## Measurement design

Modes are distinct: **MockMvc** measures in-process request handling with local dependencies; **local HTTP** includes embedded server and loopback; **JVM/process** includes startup, GC and native memory; **container** includes cgroup CPU/memory and nginx if the Zoho image is used; **hosted HTTP** includes ingress/network/provider effects and requires later authorization. Never pool these samples. For each run record git tree, Java/build/image digests, JVM flags, effective profile, Hikari settings, PostgreSQL/Redis versions, fixture checksum, host available memory, warm-up, concurrency, arrival model, sample count, timestamps and job activity. Use [result schema](phase-09f1-benchmark-result-schema.csv), with `NOT_MEASURED` for absent fields.

Run cold startup and first request separately. For warm requests use at least 5 warm-ups and 30 measured samples for low-cost reads, matching Phase 09A; quote uses no more than 24 measured requests within its principal quota. For comparative acceptance, propose **three independent runs** per checkpoint and workload under identical conditions, with new processes and a fresh equivalent fixture each run; pair run order where feasible to reduce drift. This is a proposed protocol, not an approved SLA. Report each run and median-of-run medians; show range and sample count. Use nearest-rank p95/p99 from sorted valid success latencies at rank `ceil(p*n)` and never treat a 24–30-sample p99 as reliable tail evidence. Report expected 429/403/409 separately, not in success latency. No production-traffic distribution is known; all mixes in the catalogue are synthetic assumptions. Prior Phase 09A warm p50 and SQL counts are reference evidence, **not** compatible with a future HTTP run without rerunning both checkpoints under one protocol.

## Correctness and proposed acceptance

Hard gates before considering any performance change: live session revocation, tenant and STAFF/OWNER scope, MFA/fresh MFA, CSRF/CORS, Redis fail-closed behavior, private-document access, no double booking or overlap, authoritative availability/expiry, idempotent payment and duplicate webhook handling, durable refund REVIEW before POST, uncertain refunds remaining in REVIEW, and one ledger effect per financial action. Reuse focused `OperationsTest`, `AuthIntegrationTest`, `AdminMfaSecurityTest` and relevant Phase 08C tests as prerequisites; do not repeat the entire suite without code changes. All providers remain mocked and synthetic.

**Proposed for owner review:** no unexpected 5xx/timeouts in bounded approved workload; no OOM or container termination; no sustained Hikari pending queue/connection exhaustion; no correctness invariant failure; no unexplained material latency regression in repeated comparable runs; results reproducible with recorded environment and uncertainty. These are evaluation criteria, **not production SLAs or approved numerical latency targets**. The known 10-to-9 SQL reduction for normal rated pages is the only controlled query-count target. Do not claim p95 improvement from Phase 09A's small exploratory samples. A security 429 is expected only if the workload intentionally reaches the actual configured limit; it is never a successful business operation.

## Execution profiles and gates

| Profile | Scope | Entry gate | Result boundary |
| --- | --- | --- | --- |
| A minimal local | 100 shops; sequential reads, then at most 2 workers; PostgreSQL and security Redis only | Adequate measured host headroom and accessible Docker | Validates harness and correctness, not production capacity. |
| B representative local | 1,000 shops; sequential, 2 and 4 workers; optional 8 only with headroom; JVM/pool/worker metrics; three independent comparable runs | Profile A green, stable memory, no paging/exhaustion | Local comparative evidence only. |
| C hosted acceptance | Separately authorized synthetic traffic with verified account quotas and test providers | Explicit hosted approval and safety plan | Hosted evidence, never inferred from A/B. |

Stop on severe available-memory decline or sustained paging, JVM OOM, killed container, connection exhaustion, unexpected 5xx/timeouts, booking inconsistency, or financial invariant failure. Capture diagnostics before cleanup. Do not raise concurrency to hide a failing stage. Phase 09E.2 saw only 0.63–0.75 GB available and denied Docker access; these are historical samples, not a current measurement. Phase 09F.2 execution remains blocked until current headroom and Docker access permit Profile A. Existing virtual threads, Java 21, Spring Boot 4.2.0, prod Hikari max 15/5 s acquisition timeout, security Redis 2 s timeouts, and Zoho nominal ~717 MiB heap target remain unchanged.

## Architecture boundary

Option A stays selected: React Query plus optimized PostgreSQL; no public backend Redis or Caffeine cache. A future booking service comparison would need separate JVM/native budgets, pool envelopes, worker ownership, cross-service request/transaction latency, failure isolation and financial reconciliation while proving the same booking and security guarantees. Planning does not authorize extraction or a paid tier. Phase 09E.1 browser measurement remains blocked and is outside this backend benchmark.
