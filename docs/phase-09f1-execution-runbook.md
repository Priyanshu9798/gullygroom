# Phase 09F.1 future execution runbook — unexecuted

This runbook prepares Phase 09F.2; it does **not** authorize or record a benchmark run. Use one agent and sequential workloads. Never use production data, hosted endpoints or real provider calls in local profiles. Do not change Git history or the current working tree to compare commits; use isolated checkouts only during a separately authorized execution phase.

## 0. Go/no-go and provenance

Read the [master register](gullygroom-master-outstanding-work.md), especially GG-OUT-022–036. Record `git rev-parse HEAD`, `git status --short`, Java version, Maven version, Docker availability, available host memory and swap, local CPU count and exact container memory limits. Check fixture generator revision and checksum. Stop if current headroom cannot support one backend plus one PostgreSQL and one Redis, or if Docker remains inaccessible. Historical 0.63–0.75 GB memory and denied Docker access blocked Phase 09E.2; do not treat them as current readings. Check credentials are synthetic; never log secrets or connection URLs.

## 1. Baseline and harness integrity

Reuse Phase 09A `Phase09aPerformanceTest` in its existing checkout as a **MockMvc** reference only when resource gate permits. Its historical command is `mvn -q '-Dtest=Phase09aPerformanceTest' -DforkCount=0 test` from `gullygroom_backend`; it is **not run in Phase 09F.1**. For 08E-before versus 09A-after, prepare equivalent test-only harness at each isolated checkout because the 08E commit predates this test class. Confirm identical synthetic SQL distribution, Flyway level compatibility, runtime profile, SQL logging, metrics, JVM flags and rate-limit rules before comparing. If parity is impossible, label results exploratory. Do not build historical checkouts in this preparation phase.

## 2. Profiles A and B

Start only necessary disposable PostgreSQL and Redis, then one backend, once memory gate is green. Profile A: 100 shops, sequential reads, then two workers; sample first request and warm requests separately. Profile B: 1,000 shops; sequential, two and four workers; eight only if memory/CPU/pool headroom remains adequate. Complete one mode at a time: MockMvc, then real loopback HTTP, then JVM/container diagnostics. Never merge their latency distributions. Run no browser. Use fixture seed 911 for new generators and Phase 09A's exact SQL shape for rated comparison; verify counts and business invariants before sampling. Each independent comparative run gets a fresh equivalent fixture and process. Record start/end UTC and sample counts.

For local HTTP, use the existing backend package and a bounded standard-library client or approved test-only tooling only after verifying route contracts and credentials. Do not introduce k6, Gatling, JMeter or dependencies without approval. Record the load generator revision and whether it uses closed-loop or paced arrivals. Keep real Redis rate limiting active; check current `ApiAbuseLimits`, `VisitLimits` and `RateLimitProperties` rules before assigning attempts. Use legitimate synthetic accounts; separate 2xx, expected 401/403/409/429, unexpected 4xx/5xx and timeouts. No 429 contributes to business throughput.

## 3. Measurement collection

- **JVM:** capture `jcmd <pid> VM.flags`, `GC.heap_info`, `Thread.print` (redact content), and JFR/GC logs where supported. For native memory, start a separate disposable diagnostic JVM with NMT; document its overhead and do not compare its latencies against a non-NMT run. Measure heap used/committed/max, metaspace, code cache, buffers, thread stacks, allocation, GC count/pause, virtual-thread events/pinning and process RSS. Do not infer a leak from two samples.
- **Startup:** timestamp process launch, context initialization, Flyway validation, dependency checks, HTTP bind, readiness and first successful request. Zoho nginx listening is not Spring readiness. Separate cold start from warm request distributions.
- **Hikari/PostgreSQL:** sample active/idle/total/pending during load, acquisition timer and timeouts, DB active/idle-in-transaction/lock waits, transaction/connection holding times and approximate SQL statement counts. Production max 15 per instance and 5 s acquisition timeout are source values, not measured peak usage. Never tune pool or transaction boundaries in this phase.
- **Redis:** sample client connection count, used memory, command counters, eviction/timeout/error metrics and bounded command RTT. A local Redis server command delta is not an Upstash billed command count. Preserve security Lua, TTLs and fail-closed behavior.
- **Jobs:** run idle and bounded active fixtures separately, with mocked providers. Record worker name, executions, SQL, connection use, CPU, allocations, duration, overlap/claim correctness and external call attempts. The source-derived 27,648 daily invocations per always-on instance is not a measured rate or query count. No schedule, batch or retry change.
- **Container/host:** sample cgroup/container CPU and peak memory, Java and nginx RSS, host available memory and paging during the same workload. Record exact image digest and launch path. Do not equate Java heap with container RSS.

The [CSV schema](phase-09f1-benchmark-result-schema.csv) is a header-only template. Make one row per checkpoint × fixture × workload × runtime mode × concurrency × independent run. `benchmark_id` must uniquely identify the run. Use numeric values only for observed quantities; use literal `NOT_MEASURED` for absent values, never zero as a placeholder. `successful_requests` is 2xx business success; `expected_rejections` records deliberate 401/403/409/429 separately in run notes; `unexpected_errors` excludes those expected outcomes. `throughput_per_second` uses successes divided by measured duration in seconds. `latency_*` describes only successful sampled requests in milliseconds. `sql_statement_count` records scope and source in `limitations`; never confuse it with distinct SELECT count. `redis_provider_billed_commands` stays `NOT_MEASURED` without provider evidence. `correctness_result` is PASS/FAIL/NOT_MEASURED with linked assertion evidence. Avoid personal data, tokens and raw financial IDs in results.

## 4. Comparison and safety

Run three independent comparable repetitions per checkpoint/workload as a **proposed** procedure; report raw per-run rows and median-of-run medians plus range. Nearest-rank percentile: sort success latencies and select one-based index `ceil(p*n)`, with p=0.50/0.95/0.99. Small n makes p99 almost the maximum and does not establish tail reliability. Separate cold, first, warm sequential, warm concurrent and job-overlap conditions. Compare only same hardware, JVM, image, database/Redis versions, fixture, rate rules, profile and diagnostics overhead. Report environmental drift and do not claim gain if confidence is inadequate.

Before and after each mutation workload, assert no double booking, valid hold expiration, tenant isolation, one financial capture/journal effect, durable refund REVIEW before provider POST and no blind retry of uncertain outcomes. Reuse Phase 08C/08B focused tests rather than replacing them with latency samples. Stop immediately on OOM, killed container, sustained paging, Hikari exhaustion, unexpected errors/timeouts, authorization regression or booking/financial invariant failure; preserve diagnostics and record the failed run separately.

## 5. Hosted profile C

Requires separate approval. Verify actual Catalyst, Neon, Upstash and storage entitlements before designing bounded synthetic hosted traffic. No real customers or financial operations. Use approved Razorpay Test Mode and storage fixtures only under their own acceptance plan. Hosted ingress/network and provider effects are never inferred from loopback runs.

## Exit from 09F.2

Only measured, reproducible results and linked correctness checks can update GG-OUT-022–036. Any tuning of JVM, Hikari, Redis, worker schedules, database mode, dependencies or architecture requires separate evidence and user approval. Phase 09F.1 documentation alone closes none of those items.
