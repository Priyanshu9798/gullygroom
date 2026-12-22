# IMG-11 and IMG-13 measured local results

With a 400 ms delayed synthetic directory response, layout-shift attribution identified site-footer and notice-box after the one-line loading state. Catalog now reserves 60vh during loading and prioritizes the first card. Edge on this laptop used local Vite preview of the production bundle, eight synthetic results, real local WebP files with per-item URLs and no provider calls. Cold pages sampled 1.5s after first decoded fixture. Recorded layout shift is the sum without recent input over this short window. These are single lab samples, not field or percentile data.

|Viewport|Before LCP / shift|After LCP / shift|Initial image bodies|Duplicates / errors|
|---|---|---|---|---|
|390x800 DPR 2|928 ms / 0.34470|916 ms / 0.000125|186192 B, 4 requests|0 / 0|
|1366x800 DPR 1|628 ms / 0.25900|600 ms / 0|372384 B, 8 requests|0 / 0|

Before delay injection, mobile shift varied from 0 to 0.3599. After correction mobile first request started at 725 ms, remaining three at 736 ms. Desktop first at 553 ms, remaining seven at 563 ms. Listings depend on directory data. No serial image chain appeared. No claim about hosted latency, CDN transfer, gallery query counts or real users.

Run npm run build then set GG_DIRECTORY_TRACE=true and GG_LIST_DELAY=400 in the frontend shell with playwright-core on NODE_PATH. Run node media-browser.mjs. The separate failure harness uses synthetic responses for success, 401, 403, 404, unsupported bytes, slow response and broken fallback. It checks attempt counts, not provider codecs.

PostgreSQL 18.7 EXPLAIN ANALYZE BUFFERS on 20000 rows in a transaction-local copy of media_assets including indexes. 20-shop cover query used the shop/kind/target/state/position index in 0.107 ms. Due cleanup selection used retry_at in 0.044 ms. Local single samples, no production plans. No new index or cache. Batched cover lookup and existing address join preserved.

## Earlier measurements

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

## R6 controlled follow-up

65b524c introduces GG_TIMED_LOAD=true and an existing-image option in phase06_smoke.py. With the matching JAR present run python -Bu src/test/phase06_smoke.py from backend. Set GG_EXISTING_IMAGE to the full immutable image ID from deployment-runbook.md. Add GG_RESUME_SMALL=true for the short recovery sequence. Production image, 2 CPUs, 1 GiB, same JVM limits with bounded GC log, fresh disposable PG18.7 and Redis 7.4.12, empty directory. Closed-loop clients cycle the same three public GETs, 4s warmup per level, 20s measured plus drain. Cold readiness 27.39s and 15.37s in the two processes, excluded. CPU percentages use one core as 100%. DB column is a midpoint count of database connections and active sessions, not Hikari checkout state. SQL is weighted SELECT mean in ms over a reset pg_stat_statements interval including incidental statements. Redis is an in-container redis-cli latency sample in ms, not backend latency.

|Clients|Calls|RPS|p50|p95|p99|Errors|CPU %|Threads|GC pauses|DB total/active|SQL ms|Redis ms|
|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---|---:|---:|
|1|1638|81.9|9.69|28.06|35.26|0|57.7|32|8|3/0|.0422|.36|
|5|6409|320.1|12.21|29.41|41.77|0|170.1|32|31|7/1|.0455|.35|
|10|8819|440.4|18.69|45.79|60.26|0|199.4|32|43|12/2|.0461|.33|
|25|8493|424.0|59.61|99.11|132.78|0|200.4|31|41|15/0|.0525|.33|
|50|8518|420.3|106.32|207.04|276.62|0|199.9|31|41|15/3|.0534|.49|
|50|7923|393.3|113.98|218.15|289.14|0|201.0|31|39|15/0|.0558|.32|
|25|8093|403.9|62.26|99.57|126.47|0|200.8|32|39|15/1|.0540|.31|
|10|7932|396.1|21.10|51.49|73.77|1|199.0|32|38|15/3|.0491|.57|
|10 resumed|9344|466.6|16.19|46.29|69.04|0|197.0|33|44|12/0|.0421|.28|
|5 resumed|4345|216.9|17.94|48.81|81.93|0|161.7|32|20|12/1|.0557|.57|
|1 resumed|1569|78.4|10.02|31.20|41.35|0|50.6|31|7|12/0|.0440|.43|

First run stopped after one non-200 or transport error. Original aggregate lacked the status. Added status histograms and warmup checks, resumed the final three levels on a fresh process. Windows are not independent capacity trials. Midpoint cgroup usage ranged from 359084032 to 441896960 bytes. Last sampled GC heap transitions in the two 25-worker intervals were 99M to 61M and 102M to 63M. No sustained heap series, application queue delay, busy thread count or direct Hikari acquisition traces. At 10+ workers CPU approached the two-core quota while throughput flattened and latency increased. No evidence establishes a DB bottleneck or why the prior 75-call 25-worker sample reached 1225.65 ms. New p95s at 25 were 99.11 and 99.57 ms. No tuning justified. Resumed run also confirmed dependency failure and recovery (503 readiness and 200 liveness for Redis then PostgreSQL, both recovered, graceful stop 143).
