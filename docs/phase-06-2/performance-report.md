# Performance and dependency failures

Local Linux AMD64 prod, 2 CPUs, 1 GiB, PG18.7 and Redis 7.4.12 disposable. Readiness 32.72 seconds from docker run including container setup. Memory sample 340.9 MiB and pre-outage peak 413552640 bytes (394.4 MiB), zero OOM kills at sampling. Shutdown 2.29 seconds, Spring graceful, exit 143, Docker OOM false. Another test JVM was active during part of the run. No causal startup comparison to v10. Individual JVM, Spring, Flyway, Hikari, Hibernate and Redis startup durations NOT MEASURED separately for this image.

20 warm local calls per empty-data route. Median/p95 ms and total SELECTs from pg_stat_statements after reset, excluding selected background tasks.

|Route|Median|p95|SELECTs|
|---|---:|---:|---:|
|Directory|15.925|27.56|20|
|Ranked|13.035|17.34|40|
|Public reviews|16.265|31.74|60|

One empty salon_scores plan executed in 0.399 ms. No populated plan comparison. Short mixed-route bursts used the following maximum client worker counts.

|Workers|Requests|Requests/s|p50 ms|p95 ms|Errors|
|---:|---:|---:|---:|---:|---:|
|1|30|45.0|18.2|39.74|0|
|5|30|105.0|43.55|100.23|0|
|10|30|69.2|103.86|236.75|0|
|25|75|47.7|217.71|1225.65|0|
|50|150|143.1|304.23|535.25|0|

315 requests, 0 errors. Non-monotonic tail latency at 25 workers warrants a controlled longer run before capacity decisions. No production throughput inference. See [hold contention](booking-concurrency-report.md).

Stopping each local dependency in turn yielded readiness 503 and liveness 200. Both recovered on the first poll after restart. Directory GET passed after each. Production dependency failure behavior remains unverified. Image delivery bytes and comparative Lighthouse NOT MEASURED. No speculative resource, cache or pool changes.
