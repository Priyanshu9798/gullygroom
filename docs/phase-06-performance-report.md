# Local performance evidence

## Production build

Compiled the baseline archived from 32439ea4 and the Phase 06 branch with the same lockfile, Node 22.14.0 and npm run build. Vite reports decimal kB. Named chunks can move imports between files. A chunk delta alone is not total route transfer.

|Chunk|Baseline kB|Phase 06 kB|Baseline gzip kB|Phase 06 gzip kB|
|---|---:|---:|---:|---:|
|index JS|494.46|456.06|153.98|141.59|
|client|58.77|87.52|20.52|29.03|
|Visits|23.51|24.87|8.38|8.82|
|customer|30.27|31.35|8.20|8.58|
|owner|47.30|47.63|12.73|12.83|
|admin|16.30|16.52|4.67|4.73|
|staff|0.51|0.55|0.33|0.35|
|panels|30.15|33.15|9.55|10.45|

The shared client chunk grew by 8.51 kB gzip. Visits, owner, customer and panels also grew. Dashboard data requests are deferred until the analytics disclosure is opened. Review images are lazy, and no provider request is necessary for API startup.

## Initial homepage comparison

Three local mobile Lighthouse performance runs per build used headless Edge, gzip, loopback, blocked third-party fonts and deterministic salon fixtures. Baseline scores 31, 61, 80 with LCP 6693, 3216, 3172 ms. Intermediate Phase 06 scores 26, 84, 82 with LCP 9494, 3093, 2986 ms. All CLS values were zero. Median local script transfer increased from 198789 to 205839 bytes. Median total transfer increased from 499815 to 506918 bytes. Images stayed at 284184 bytes. Concurrent local verification caused substantial timing variability, including a slower cold sample. Do not infer a production speedup.

## Query strategy

Discovery batches summary lookup for a page of shop IDs, with separate ranked and standard paths. Live PostgreSQL aggregates avoid counter reconciliation. Public rating data uses three queries per feed request for summary, distribution and page, with correlated photo and reply lookups. Directory and options join score projections. The original client drained all cursor pages. The release candidate fetches one 30-row page at a time plus membership lookups for visible targets when the first page is incomplete. The total count still depends on collection size and membership requests can grow with the displayed directory. The full-table cost of recomputing priors, correlated subplans, per-shop owner feeds and many saved targets need larger-data profiling before scale-up.

## Final mobile comparison

One further Lighthouse sample per build and route under the same local fixture setup, concurrent with other test work. Times in milliseconds and transfer in bytes.

|Route and build|Score|LCP|CLS|Requests|Images|JS|Total|
|---|---:|---:|---:|---:|---:|---:|---:|
|Home baseline|71|4049|0|14|284184|198789|520354|
|Home final|91|2948|0|17|284184|207096|528734|
|Salon baseline|72|3507|0.239|15|92138|198789|328778|
|Salon final|74|3593|0|19|92138|207096|337374|

Salon LCP increased by 86 ms. Both pages transferred more JavaScript. Single measurements cannot establish causality.

## Production-profile loopback sample

After warmup, 20 serial GETs each through nginx with an empty disposable PostgreSQL 18.7 database. Median and nearest-rank p95 in milliseconds. Filtered pg_stat_statements SELECT totals may include background work.

|Path|Median|p95|SELECT total|
|---|---:|---:|---:|
|/api/v1/shops|10.685|28.56|20|
|/api/v1/shops?topRated=true|11.13|29.82|40|
|/api/v1/shops/demo/reviews|11.255|26.30|60|

EXPLAIN ANALYZE for salon_scores filtered by shop 1 used review_recent with zero rows. The receipt_shop bitmap path never executed. Planning took 6.150 ms and execution 0.357 ms. Repeat on representative populated fixtures before setting latency targets.
