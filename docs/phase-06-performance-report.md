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

## PR 6 correction batch — comparable mobile detail measurements

Compared the clean production build of 6e1ead2 before runtime changes with the optimized build of f6aa250. Later changes before acceptance were tests only. Local headless Edge Lighthouse mobile simulation used the same gzip loopback fixture and blocked third-party fonts. Each cold navigation reset storage and was followed by a warm navigation retaining the public static asset cache. The fixture served a synthetic salon, a 180 ms delayed media response, the same 640/1024 local WebP stand-ins for signed variants, empty service and team arrays and no live provider. The fixture offered cover metadata on detail in both runs. The baseline ignored it. These requests measure the client waterfall, not hosted provider latency.

|Run|Score|LCP ms|CLS|Local requests|Image transfer bytes|Total transfer bytes|
|---|---:|---:|---:|---:|---:|---:|
|Baseline cold 1|64|3852.29|0.297|20|184348|432446|
|Baseline cold 2|70|3611.18|0.313|20|184348|432446|
|Baseline cold 3|72|3387.71|0.313|20|184348|432446|
|Candidate cold 1|86|3383.45|0|19|92174|340595|
|Candidate cold 2|87|3457.30|0|19|92174|340595|
|Candidate cold 3|87|3458.50|0|19|92174|340595|
|Baseline warm 1|84|1380.69|0.313|19|0|2553|
|Baseline warm 2|84|1380.67|0.313|19|0|2553|
|Baseline warm 3|84|1380.92|0.313|19|0|2553|
|Candidate warm 1|100|1380.75|0|18|0|2555|
|Candidate warm 2|100|1381.12|0|18|0|2555|
|Candidate warm 3|100|1380.89|0|18|0|2555|

Lighthouse identified the footer moving into a new position as asynchronous detail content arrived. The baseline fetched the fallback and then the cover. Reserving route and cover space and using the detail response reduced measured CLS to zero and removed one image transfer. Median cold LCP improved 154 ms but still exceeded 2500 ms. Warm LCP was effectively unchanged. JS transfer grew from 209689 to 209996 bytes, an overhead of 307 bytes. No conclusion about live CDN performance follows from these fixtures.

Listing thumbnails use existing small signed variants up to 640 px when available. The first detail render can reuse the current public listing cover and then uses the authoritative detail response. The homepage hero already used a responsive priority image with intrinsic dimensions. Gallery and portfolio retain lazy loading and explicit expansion. Service and barber images keep their existing small sizes. Individual barber review feeds still mount only when opened. No media authentication or private cache policy changed.
