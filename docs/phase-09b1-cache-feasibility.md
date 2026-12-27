# Phase 09B.1 public cache feasibility

**Scope:** read-only architecture assessment and disposable synthetic experiments on `feature/phase-09-performance-optimization` at `76a4a85104f94214913cbedefdcdda9c10188fbd`. No application cache, dependency, migration, hosted resource or security setting was changed. The only pre-existing untracked files were Catalyst CLI configuration. **Owner decision:** Option A, retain React Query and optimized PostgreSQL as the Phase 09B architecture. No backend cache pilot is authorized by that decision.

## Implemented inventory

`RedisConfig` exposes a `StringRedisTemplate` through Spring Data Redis/Lettuce; configured connect and command timeouts are 2 seconds. `RedisRateLimiter` uses one Lua `EVAL` per protected request, with `INCR`, first-hit `PEXPIRE`, and `PTTL` inside the script. `gg:rl:<bucket>:<scope>` keys last for the configured window, including 60 seconds for public catalog and slot lookup. `SmsLimitService` uses one Lua reservation with daily `gg:sms:daily:<date>` keys expiring after two days and monthly `gg:sms:monthly:<month>` keys expiring after 32 days. Both services fail closed. PostgreSQL remains authoritative for refresh sessions, role/status and booking/financial state. No backend `@Cacheable`, `CacheManager`, public Redis value namespace, or application in-memory cache was found. Targeted Maven dependency tree showed transitive `spring-context-support` through Spring Data Redis, but **no Caffeine artifact** or cache starter. A Caffeine pilot requires an approved new dependency.

Customer frontend `App.jsx` sets React Query default `staleTime=30s`, retry false and `refetchOnWindowFocus=false`. Public `catalog.jsx` overrides list and detail to 60s and public media to 120s; `home.jsx` uses 60s and `booking/wizard.jsx` keeps availability at zero stale time. Search input uses 220ms suggestion debounce and 260ms live search delay. React Query deduplicates concurrent requests by identical query key within one client; it does not share responses across clients. Query keys include the filter object, page, slug or media identifier. Public catalog invalidation after every owner mutation was **not established** by this assessment. `refetchOnReconnect` and default `gcTime` are not overridden in the inspected app; library defaults apply and may differ by installed version. No browser cache timing was measured. Public controllers do not set explicit positive HTTP caching; media authorization endpoints explicitly use `no-store`, including private avatars and review evidence. Do not infer browser or CDN reuse from React Query reuse.

## Cache boundary and correctness inventory

| Public route/boundary | Phase 09A bytes / logged SQL | Mutation and visibility concern | Feasibility |
| --- | ---: | --- | --- |
| `/api/v1/shops` homepage, city, name and rated pages | 5,717–5,959 / 9 typical | Creation, publication, status, name/address, ratings, amenities, cover and filters affect many keys; search/page cardinality is high | Candidate only for bounded hot keys after visibility design. |
| `/api/v1/shops/{slug}` detail | 1,420 / 7 | Suspension, slug, schedule, address, amenities, cover and owner edits; published visibility must be checked | Candidate for a smaller versioned public projection; full response needs broad invalidation. |
| `/api/v1/shops/{slug}/services` | 2,063 / 10 | Price/service/staff/readiness changes; displayed price cannot authorize a quote | Candidate only for display fields after mutation map is complete. |
| `/api/v1/amenities` and service categories | 456 / 3 for amenities | Admin catalog edits; cheap DB query and low size | Safe shape, low measured benefit. |
| `/api/v1/shops/{slug}/reviews` and rating summary | 4,762 / 8 | Review publication, moderation and visibility; summary and page must agree | Possible short-lived projection, invalidation is nontrivial. |
| `/api/v1/shops/{id}/offers` | 190 / 1 | Start/end time and redemption eligibility; endpoint and personalized semantics must be rechecked | Weak benefit; no pilot. |
| `/api/v1/shops/{slug}/media` | 2 / 0 in disabled local provider | Publication, deletion and private media restrictions | No performance evidence; do not cache. |

The public response shape and validated filter values must be established at the controller boundary. A cache key must include type, schema version, public shop ID or exact slug, all effective filters, sort, page and size, and locale if it affects output. A safe draft is `gg:pub:v1:<type>:<sha256-of-canonical-validated-dimensions>`, with a bounded readable type and no user IDs, tokens or tenant-private values. Preserve the actual PostgreSQL substring semantics: case conversion, Unicode folding and whitespace trimming are **not** assumed equivalent until tested. Distinct inputs remain distinct keys by default. Admit only validated, popular first pages or known shop IDs; cap query and result bytes and reject high-cardinality one-off searches. Negative caching needs publication/visibility invalidation and is deferred. Use versioned JSON DTOs rather than Java native serialization; do not cache full framework entities.

Mutation sources include shop create/status/name/address controllers, owner service and price edits, amenity administration, reviews and moderation, media publication/removal and salon offers. Invalidation must follow a committed database transaction. A fill that begins before an edit can still publish stale data after an after-commit delete; a per-shop/public-generation check before and after load or another proven version strategy is required across instances. Immediate suspension, deletion and private-media removal need authoritative visibility enforcement even on hits. A TTL alone does not satisfy that requirement. Quotes, final availability, holds, confirmation, payments, refunds, settlements, live sessions, staff/admin authorization and MFA remain uncached and must revalidate current PostgreSQL state. The shared booking schema and transaction boundary in [the extraction assessment](future-booking-service-extraction.md) remain authoritative.

Concrete mutation entry points include `OwnerShopController` create/edit/address/amenities/pause/resume/archive, `AdminShopController` approve/reject/suspend/restore and amenity edits, `CatalogService` service create/update/archive/image, `Reviews` and `ReviewDiscussion` publication/moderation, `MediaController` finish/delete/order, and `SalonOfferController` create/status. Shop status/name/address changes affect list/search/location/detail keys; service changes affect services, prices and booking readiness displays; review changes affect ratings, rated ranking, summary and review pages; media changes affect covers and metadata; offer changes affect display and eligibility. Offer clock transitions can happen without a write, so expiration must also be respected on a hit. The current code has no cross-instance public-cache invalidation contract. Suspension or deletion cannot wait for a 15-second TTL to expire.

## Deterministic synthetic reuse model

Run `python scripts/phase09b1_cache_feasibility.py`; the script uses seed 911, a virtual clock, 600 requests per workload at two requests/second over 300 seconds, and 20 synthetic clients. It is a model, **not measured browser or hosted traffic**. A repeats ten popular salons across detail/services; B repeats homepage/city/pages; C repeats six terms with casing differences; D uses 600 unique search/filter/page keys; E draws a documented weighted mix from nine route types; F repeats detail/services with broad invalidations at 60, 150 and 240 seconds. Frontend modeling gives each client a 60-second key-specific reuse window; this simplification omits gcTime, focus/reconnect, network retry and real navigation. TTL starts at insertion and is not refreshed on hits. A model hit is only a potential DB read avoided, subject to safe admission and visibility checks.

| Workload | Unique keys | Hit % at 15/30/60/120/300/900s | Peak active entries at 60s | 60s hits after modeled frontend reuse |
| --- | ---: | --- | ---: | ---: |
| A popular detail/services | 20 | 50 / 66.7 / 83.3 / 90 / 96.7 / 96.7 | 20 | 0 of 100 backend requests; 500 stayed in clients |
| B homepage/location | 9 | 90 / 90 / 94.5 / 96 / 98.5 / 98.5 | 9 | 567 of 600 |
| C repeated search | 12 | 80 / 90 / 90 / 94 / 98 / 98 | 12 | 540 of 600 |
| D high-cardinality search | 600 | 0 at every TTL | 120 | 0 of 600 |
| E mixed | 69 | 36.8 / 52.3 / 65.7 / 77 / 88.5 / 88.5 | 48 | 339 of 541; 59 stayed in clients |
| F edits and visibility | 20 | 46.7 / 66.7 / 80 / 86.7 / 86.7 / 86.7 | 20 | 0 of 120; 480 stayed in clients |

At 60s the mixed model has 394 hits, 206 misses, 137 replacement events and an **upper bound** of 3,364 logged SQL executions avoided before frontend reuse; after simplified frontend reuse, it has 339 hits, 202 misses and upper bound 2,883. Those logged counts include work that a response cache may still execute (security rate limiting, transaction/session handling and visibility checks), so neither bound is a forecast of actual database savings. High-cardinality searches create 600 misses and zero savings at every TTL; longer TTL only grows active entries. 300/900s maximize synthetic hit ratios but extend stale windows and are unsuitable for changing salon visibility, prices, ratings or offers. The F invalidation model assumes reliable broad invalidation; real distributed races remain unproved.

The full pre-frontend model follows. All rows have 600 eligible synthetic requests. `Churn` counts replaced expired entries and entries removed at the three modeled F edits; it does not count every key that merely reaches expiry without another request. Peak counts only unexpired entries. Potential stale window is bounded by each row's TTL **only if** visibility rules permit such delay; security-sensitive removals require immediate authoritative enforcement. Extra Redis commands for a naive cache-aside implementation equal `eligible + misses`, before invalidation and monitoring.

| Workload | TTL s | Unique | Hits | Misses | Peak active | Churn | Upper logged SQL avoided |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| A popular | 15 | 20 | 300 | 300 | 20 | 280 | 2,550 |
| A popular | 30 | 20 | 400 | 200 | 20 | 180 | 3,400 |
| A popular | 60 | 20 | 500 | 100 | 20 | 80 | 4,250 |
| A popular | 120 | 20 | 540 | 60 | 20 | 40 | 4,590 |
| A popular | 300 | 20 | 580 | 20 | 20 | 0 | 4,930 |
| A popular | 900 | 20 | 580 | 20 | 20 | 0 | 4,930 |
| B browse | 15 | 9 | 540 | 60 | 3 | 51 | 4,860 |
| B browse | 30 | 9 | 540 | 60 | 6 | 51 | 4,860 |
| B browse | 60 | 9 | 567 | 33 | 9 | 24 | 5,103 |
| B browse | 120 | 9 | 576 | 24 | 9 | 15 | 5,184 |
| B browse | 300 | 9 | 591 | 9 | 9 | 0 | 5,319 |
| B browse | 900 | 9 | 591 | 9 | 9 | 0 | 5,319 |
| C search | 15 | 12 | 480 | 120 | 6 | 108 | 4,320 |
| C search | 30 | 12 | 540 | 60 | 6 | 48 | 4,860 |
| C search | 60 | 12 | 540 | 60 | 12 | 48 | 4,860 |
| C search | 120 | 12 | 564 | 36 | 12 | 24 | 5,076 |
| C search | 300 | 12 | 588 | 12 | 12 | 0 | 5,292 |
| C search | 900 | 12 | 588 | 12 | 12 | 0 | 5,292 |
| D unique | 15 | 600 | 0 | 600 | 30 | 0 | 0 |
| D unique | 30 | 600 | 0 | 600 | 60 | 0 | 0 |
| D unique | 60 | 600 | 0 | 600 | 120 | 0 | 0 |
| D unique | 120 | 600 | 0 | 600 | 240 | 0 | 0 |
| D unique | 300 | 600 | 0 | 600 | 600 | 0 | 0 |
| D unique | 900 | 600 | 0 | 600 | 600 | 0 | 0 |
| E mixed | 15 | 69 | 221 | 379 | 25 | 310 | 1,933 |
| E mixed | 30 | 69 | 314 | 286 | 36 | 217 | 2,715 |
| E mixed | 60 | 69 | 394 | 206 | 48 | 137 | 3,364 |
| E mixed | 120 | 69 | 462 | 138 | 61 | 69 | 3,917 |
| E mixed | 300 | 69 | 531 | 69 | 69 | 0 | 4,479 |
| E mixed | 900 | 69 | 531 | 69 | 69 | 0 | 4,479 |
| F edits | 15 | 20 | 280 | 320 | 20 | 300 | 2,380 |
| F edits | 30 | 20 | 400 | 200 | 20 | 180 | 3,400 |
| F edits | 60 | 20 | 480 | 120 | 20 | 100 | 4,080 |
| F edits | 120 | 20 | 520 | 80 | 20 | 60 | 4,420 |
| F edits | 300 | 20 | 520 | 80 | 20 | 60 | 4,420 |
| F edits | 900 | 20 | 520 | 80 | 20 | 60 | 4,420 |

## Measured local payload and Redis probe

Phase 09A recorded one final serialized response size per medium route, not a response-size distribution: 12 public route examples ranged from 2 bytes (disabled media) to 5,959 bytes (rated), with a cross-route median of 3,051.5 bytes. List 5,727, city 5,717, name search 5,726, detail 1,420, services 2,063, reviews 4,762, amenities 456 and offers 190 bytes. A p95 payload size is **not available**. DTO repetition and actual serialization CPU were not separately measured. The plan would admit a maximum 16 KiB value and a 256-entry/2 MiB local cache per process as *provisional pilot bounds*, not measured production requirements; Java object/GC overhead remains unknown.

The optional `--redis-port` probe used one separate disposable Redis 7.4.12 container, nine synthetic values sized from the above samples, 209 loopback GETs and nine each timed SET/DEL commands. Values used deterministic dummy bytes, not real JSON or customer data. Median/p95 in microseconds: GET **529.7/618.0** (n=209), SET EX **541.4/565.9** (n=9), DEL **476.9/557.0** (n=9). `MEMORY USAGE` ranged 296 bytes (190-byte offer value) to 6,216 bytes (roughly 5.7–6.0 KiB list/rated/search values); detail was 1,608 and services 2,632 bytes. The complete probe added 257 Redis server commands including INFO, MEMORY, fills and cleanup. Used memory after cleanup was 1,110,624 bytes, mostly server baseline. All probe keys used `gg:phase09b1:probe:` and were removed; the disposable instance was stopped. No application security Redis was touched. Loopback latency and open-source Redis memory do not represent hosted Upstash RTT, billing or eviction behavior.

A **second disposable** Redis container used a 2 MiB cap and open-source `allkeys-random` solely to demonstrate the failure mode. After 4,101 synthetic 1 KiB public writes, its synthetic security-shaped TTL key was missing and `evicted_keys` was 3,332. This does **not** reproduce Upstash's optimistic-volatile policy or predict its eviction probability; it proves why sharing an eviction domain is unsafe for counters. The second container was stopped. Neither experiment touched the app's Redis instance.

## Security, outages and architecture comparison

Existing public rate-limit traffic showed about three **server command-counter** increments per request in Phase 09A, while the app sends one Lua script call; internal Lua commands and initial script loading make a provider-billed request count different. Public cache-aside requires at least one GET per eligible backend request and a SET EX on a miss, plus invalidation, monitoring and retry costs. A shared cache that fills the security Redis can exhaust command quota, connections or memory. Upstash documents eviction disabled by default; enabling it can evict TTL keys and eventually non-TTL keys, so rate-limit and SMS counters cannot share that risk. Prefixes and logical databases do not isolate memory or command budgets. Redis cache timeouts must be shorter than the existing 2-second security timeout; public fallback must be bounded so a stampede does not overwhelm PostgreSQL. Security operations still fail closed. A local JVM cache avoids Redis commands but restarts cold and cannot keep multiple instances consistent without an approved invalidation mechanism.

| Option | Potential DB savings | Extra Redis / JVM resources | Consistency and operational cost | Assessment |
| --- | --- | --- | --- | --- |
| A React Query + optimized PostgreSQL | None beyond current client reuse | No new resource | Simplest, current visibility/security behavior | **Selected by owner for Phase 09B.** |
| B bounded local Caffeine | Hot cross-client reads within each process | No Redis commands; provisional 2 MiB plus object overhead/process; new dependency | Cold restarts, per-instance invalidation and stale visibility risk | Possible controlled pilot only after approval and safeguards. |
| C isolated Redis public cache | Shared hot reads across instances | GET each eligible read, SET on miss; separate provider/budget | Hosted RTT, provider cost and distributed invalidation | Defer until hosted reuse and safe isolation justify it. |
| D shared Redis with proven isolation | Shared hot reads | Same command growth on security service | Current provider eviction/quota isolation not proven | Do not use current shared instance. |
| E hybrid local + Redis | May reduce repeated Redis GETs | Both memory and Redis resource costs | Two invalidation layers and more failure modes | No evidence of incremental value. |

If a future decision reopens caching, the first *experimental* pilot candidate would target a small admitted set of **rated discovery first-page public projections** in a bounded local cache, with a 15-second TTL, authoritative visibility check on hits, version/generation check around fills, after-commit invalidation and a 16 KiB entry cap. This chooses the route with the clearest Phase 09A database cost, while keeping arbitrary search/page keys out. In the synthetic E mix, rated requests were 43/600; after simplified frontend reuse only 38 reached the backend, and a 15-second cache modeled 11 hits and 27 misses. That modest potential is a reason to require measured DB/latency benefit before rollout. The pilot is **not approved** by the Option A decision and requires separate authorization. No public cache of booking or financial data is proposed.

## Remaining gates

The owner selected Option A. Further approval is required before changing that architecture, adding Caffeine, enabling any application cache, adding Redis capacity or changing security/eviction settings. Phase 09B.2 and Phase 09B.3 are deferred conditional assessment or implementation work; neither is implemented or verified. Phase 09C frontend request optimization is the next proposed phase and has not started. Measure actual hosted key frequency, provider RTT, CPU, GC, DB load, multi-instance edit propagation, invalidation races, visibility removal, outages and sustained traffic before any future cache rollout. Phase 08 ingress, security, observability, CI, recovery and financial hosted gates remain open. **Phase 09B.1 assessment is local only; production readiness is not established.**
