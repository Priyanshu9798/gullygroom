# Phase 09 public Redis cache readiness plan

## Phase 09A evidence update

The [Phase 09A assessment](phase-09a-database-api-performance.md) measured 100 and 1,000 synthetic shops without adding a backend cache. At 1,000 shops the rated public list had the highest measured discovery cost: pre-optimization warm p50/p95 39.683/50.455 ms, 10 logged SQL executions/request and a 10.376 ms rated-count plan. A query-only change brought normal rated pages to 9 executions/request; short after-runs varied, so a Redis latency benefit is unproven. Ordinary list/search SQL plans completed in under 1 ms and frontend React Query already keeps public list/detail results fresh for about 60 seconds. Service/pricing readiness and the 50-row customer booking page cost more than simple public reads, but booking and personalized data are not shared-cache candidates.

In this local setup, each public request added three Redis commands for the existing security limiter, and Redis used about 1.22 MB after the fixture run. Authenticated `/users/me` and booking-option calls added no Redis commands; their live sessions stayed in PostgreSQL. These numbers do not predict hosted quota charges or memory under a public cache. Before any Phase 09B implementation, measure repeated request keys, hit potential, serialized entry size, command latency and eviction behavior. A distinct prefix or logical Redis DB cannot enforce security-state memory/eviction isolation. Keep caching deferred until an enforceable resource boundary is approved. Re-rank the tentative candidates below only after these measurements; rated public discovery is the first *measurement* candidate, not an approved cache rollout.

Assessment only. No public backend cache is implemented in Phase 08D. Existing Redis protects rate limits (`gg:rl:<bucket>:<scope>`, atomic Lua fixed window with `PEXPIRE`) and SMS daily/monthly spending limits (`gg:sms:daily:<date>` two-day TTL, `gg:sms:monthly:<month>` 32-day TTL). Auth refresh sessions and live revocation are in PostgreSQL, not Redis. Redis has 2-second connect/command timeouts; security operations fail closed. No backend `@Cache`/`CacheManager` or cache hit/miss metric was found. Frontend React Query already reuses public list/detail responses for about 60 seconds and media for about 120 seconds; availability has no stale time.

## Prioritized candidates

| Priority | Public read | Proposed bounded entry and TTL | Invalidate after commit |
| --- | --- | --- | --- |
| 1 | Shop detail, services/prices, amenities, service categories | Public shop version keyed by slug, 30-120 seconds; small global catalog 5-15 minutes | Shop status/name/address/services/prices/media/offer edits |
| 2 | Homepage featured/list and common location pages | Whitelisted city/filter/page/size key, 30-60 seconds | Shop publish/status, location, rating and offer changes |
| 3 | Popular normalized name searches and locations | Only accepted normalized prefixes/queries with length bounds and first few pages, 15-60 seconds | Shop name/location/status changes; short TTL as fallback |
| 4 | Public rating/review summaries and media metadata | Aggregate/detail by public shop key, 30-120 seconds | Published review, moderation, media changes |
| 5 | Active offers | Public offer list keyed by shop and date, 15-30 seconds | Offer activation/expiry/stock updates; final eligibility always DB |

There is no dedicated autocomplete endpoint to cache today. Search currently uses a case-insensitive substring predicate; measure its query plan before selecting a cache or search-index solution. Never turn arbitrary query strings, filters or page numbers into unbounded Redis keys. Normalize Unicode/case/whitespace, constrain key lengths, validate filters, cap pages and result size, and admit only high-frequency queries. Include location, filter, sort, page, size, locale and public data version in keys; do not use customer/tenant-private values in shared cache keys. Negative results may be cached for at most 10-15 seconds with strict key admission.

## Safety and resource budget

Use cache-aside reads with short TTL and bounded entries; invalidate only after a successful database commit. Coalesce concurrent fills for hot keys and add TTL jitter to reduce stampedes. On public cache failure, use a controlled PostgreSQL fallback with concurrency and query limits; keep Redis security commands fail closed. Reserve memory and connections for `gg:rl` and `gg:sms`; a separate Redis instance or enforceable eviction/memory policy may be needed before production caching, which requires a later architectural decision. Do not let public cache evictions weaken security. Measure hit/miss, fill errors, bytes, evictions, command latency, PostgreSQL query reduction and tail latency before rollout. No Redis `KEYS`/large scans on production.

Final availability and booking confirmation, payment verification, refunds, financial balances, JWT session revocation, staff/administrator authorization and MFA remain authoritative in current transactional/security stores. Do not share personalized or private responses. Roll out one read boundary at a time with synthetic correctness, invalidation, stampede and Redis outage tests; keep the existing frontend cache in the cost comparison. No implementation or dependency change is authorized by this plan alone.
