# Phase 09 performance baseline from Phase 08D

## Phase 09B.1 cache feasibility addendum

The [Phase 09B.1 assessment](phase-09b1-cache-feasibility.md) preserves Phase 09A API timings as the comparable database baseline; it did not benchmark an application cache. A deterministic seed-911 virtual-clock model used six 600-request synthetic workloads and 15/30/60/120/300/900-second TTLs. At 60 seconds the mixed workload modeled 65.7% backend cache hits before per-client reuse, and 62.7% of the 541 remaining backend requests after simplified frontend reuse. A high-cardinality workload modeled zero hits. These are workload assumptions, not observed traffic, actual SQL savings or browser behavior. An isolated disposable Redis 7.4.12 loopback probe measured GET median/p95 529.7/618.0 microseconds and 296–6,216 bytes per sample entry. Hosted latency, billable commands and eviction were not measured. See the [resource budget](phase-09b1-cache-resource-budget.md) before considering a cache architecture decision.

## Phase 09A representative local addendum

The [Phase 09A assessment](phase-09a-database-api-performance.md) and [findings register](phase-09a-performance-findings.csv) add a separate, non-comparable synthetic baseline using 100 then 1,000 shops, 1,000 then 10,000 services, 2,000 then 20,000 reviews, and 1,000 then 10,000 historical visits. Each route had five warm-ups and 30 warm MockMvc requests with live Redis limiting. At 1,000 shops, ordinary list p50/p95 was **19.479/22.952 ms**, name search **18.138/19.407 ms**, rated list **39.683/50.455 ms**, salon detail **12.702/17.285 ms**, services **23.413/26.136 ms**, authenticated `/users/me` **10.105/12.436 ms**, booking options **27.233/35.111 ms**, and a heavy customer's 50-row booking page **71.676/123.461 ms**. These are pre-optimization warm observations from a different dataset and JVM run than Phase 08D.

The rated list repeated its rating aggregation. A local query-only change reduced its logged SQL executions from **10 to 9/request** on normal pages. Same-fixture after-runs recorded rated p50/p95 **29.937/38.332 ms** and **34.882/60.178 ms**. The latency variation prevents a reliable tail-latency gain claim. All 1,000-shop SQL plans for name and city search completed in under 1 ms; no index migration was justified. A rated count over 20,000 reviews took 10.376 ms. The 40-request/four-thread list sample completed in 308 ms, with zero pool waiters at the end. No Phase 09A first-request/cold distribution, production network or sustained load measurement exists. Reproduction and limitations are in the assessment; do not compare these values to the one-shop Phase 08D numbers below as an optimization result.

With a separate clean synthetic customer and the existing quote rate limit enabled, 24 warm booking quotes had p50/p95 **30.533/37.927 ms** and about **23 logged SQL executions/request**. One hold took **106.491 ms**, logged 35 SQL executions and created a `REQUESTED` visit. This is a single creation observation with no hold percentile or contention estimate. Booking code was unchanged, so these figures have no before/after optimization comparison.

## Measured local evidence

Command: `mvn -q '-Dtest=Phase08dBaselineTest,UnexpectedExceptionLoggingTest,AdminInfrastructureControllerTest' -DforkCount=0 test` (final affected verification). Disposable PostgreSQL 17.12 and Redis 7.4.12 Testcontainers, Spring Boot MockMvc, one synthetic active shop with address and no reviews, one test JVM, sequential requests, no external network or browser. Each route received one first/cold sample, five warm-ups and 30 warm samples; each route used a distinct reserved test IP so real rate limiting stayed enabled. Percentiles are nearest-rank observations from only 30 samples; they are exploratory, not service-level targets. All measured requests returned 200, error rate 0%.

| Route | First request ms | Warm p50 ms | Warm p95 ms | Warm p99 ms |
| --- | ---: | ---: | ---: | ---: |
| Public salon list / homepage data | 381.484 | 24.169 | 31.361 | 53.290 |
| Salon name search | 25.490 | 19.186 | 24.841 | 25.249 |
| Salon detail | 114.591 | 17.962 | 21.321 | 21.728 |
| Amenities | 12.977 | 7.907 | 9.481 | 9.775 |
| Public reviews | 38.101 | 15.727 | 26.264 | 30.835 |

Measurements from the final passing focused run. Application used 150 registered meters. Observed JVM heap before 178444944 bytes, after 261806736 bytes; these two points do not indicate peak usage or a leak. CPU, database query counts, Hikari acquisition percentiles, parallel throughput, service/pricing routes, availability, booking creation and live JWT session latency were not measured. No repeated large search workload was used. The baseline's first route includes JVM/database/application warm-up. MockMvc omits network, proxy, TLS, browser and hosted cold-start latency. A single-shop dataset cannot expose production query cost or index selectivity.

## Reproduction and next measurements

Use the dedicated test class with disposable local containers; do not disable Redis security to benchmark. For Phase 09, build a representative synthetic dataset with known shop/service/review distributions and compare SQL query counts and plans for list, `%q%` search, detail, prices, ratings and offers. Measure quote, availability and booking creation with disposable booking fixtures, plus authenticated request session lookup, using the same sequential and modest-concurrency conditions. Record p50/p95/p99 only with sufficient samples, error rate, pool pressure, CPU and heap under load, and distinguish cold from warm. Avoid using these exploratory values as production latency targets.

## Future hosted procedure (deferred)

After explicit hosted authorization, identify hosting plan, region, free-tier sleep and database/Redis region, then measure first wake-up separately from steady requests, network RTT and TLS/proxy time. Use synthetic accounts and a bounded non-disruptive sample, compare server-side timers with client timings, inspect DB/Hikari and Redis telemetry, and stop before free-tier quotas or security rate limits are stressed. Do not trigger hosted services during Phase 08D.

## Phase 09C frontend addendum

The [focused frontend assessment](phase-09c-frontend-performance.md) measured Vite production bundles, not browser API latency. Splitting the customer auth form from its route guard reduced the customer entry chunk from **464.50/144.22 kB** raw/gzip to **336.17/105.22 kB**; the auth route now has a **128.05/39.35 kB** chunk. Total emitted JS was **1,216.56/364.31 kB** before and **1,217.27/366.01 kB** after. CSS stayed **80.06/15.25 kB**. Administrator baseline entry was **436.55/138.67 kB** and all emitted JS **672.24/212.90 kB**. These are output sizes, not measured navigation transfers. No browser request count, runtime render time, LCP/CLS/INP or backend savings was measured. Search already had debounce and AbortSignal; authoritative availability stayed zero stale.

## Phase 09D media addendum

The [Phase 09D assessment](phase-09d-media-storage-performance.md) measured static image file sizes and a single-run in-memory synthetic codec experiment, not browser transfer or Core Web Vitals. Both frontends contain the same 12 WebP variants totaling 522,298 bytes and four JPEG source files totaling 3,324,483 bytes. Chrome and Edge headless runs with isolated temporary profiles failed before route profiling, so image requests, cold/warm navigation bytes, LCP, CLS and decode timing in the actual application remain unmeasured. No production code or cache policy changed. See the [planning resource model](phase-09d-media-resource-budget.md); its traffic and storage figures are estimates.

## Phase 09E.1 browser profiling status

The [Phase 09E.1 diagnostic](phase-09e1-browser-profiling.md) confirmed that fresh isolated Chrome and Edge headless profiles failed to render even a minimal local data URL. Both exited `2147483651` with zero DOM output and GPU-process failure. Production builds still passed: customer entry **336.17/105.22 kB** raw/gzip and administrator entry **436.55/138.67 kB**. These remain emitted bundle sizes. Successful route profiles: **zero**; initial JavaScript transfer, API/image requests, image selection, navigation bytes, LCP, CLS and main-thread work remain **not measured**. No Phase 09C historical browser improvement is claimed.

Subsequent user-supplied Windows PowerShell observations reported 5.86 GB usable physical RAM from one detected 8 GB module, with 0.58–0.63 GB available. This establishes constrained local memory during those samples, but does not prove why browser GPU processes failed. Interpret subsequent laptop backend benchmarks with this resource limit; the independent Phase 09E.2 backend track can proceed while browser measurement remains a separate acceptance gate.

## Phase 09E.2 infrastructure addendum (28 December 2026)

The [JVM and infrastructure assessment](phase-09e2-jvm-infrastructure-performance.md), [findings](phase-09e2-performance-findings.csv) and [resource budget](phase-09e2-infrastructure-resource-budget.md) add source-verified JVM launch, Hikari, Redis, job and provider-limit inventory. This phase obtained **no application startup, heap, GC, Hikari utilization, Redis, HTTP concurrency or container measurements**: host available memory was ~0.63–0.75 GB and Docker access was denied. Analytical connection and memory scenarios are not performance measurements or approved configuration. Phase 09A API timings remain the prior local measurements; they are not Phase 09E.2 before/after results. Zero application tests were run in Phase 09E.2. Phase 09F needs a usable disposable environment and same-condition comparative samples.

## Phase 09F.1 benchmark preparation

The [plan](phase-09f1-benchmark-plan.md), [workload catalogue](phase-09f1-workload-catalogue.md), [header-only result schema](phase-09f1-benchmark-result-schema.csv) and [execution runbook](phase-09f1-execution-runbook.md) prepare comparable synthetic local measurements. No application, database, Redis, container or browser workload was run; there are **no Phase 09F.1 runtime results**, before/after gains or application test executions. Phase 09A's historical MockMvc samples remain reference evidence only. The benchmark methods require adequate current memory, accessible Docker and equivalent fixture/instrumentation at each checkpoint.
