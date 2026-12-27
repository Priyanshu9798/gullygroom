# Phase 09 performance baseline from Phase 08D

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
