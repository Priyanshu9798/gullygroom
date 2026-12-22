# Phase 05.18 | Hosted reliability and directory access

Local baseline 94e5c23d46142502322cb4f82118809973bc3821 on fix/phase-05-18-hosted-reliability. No new route probes, hosted SQL, configuration changes, deployment, Docker build or broad regression run.

## Incident evidence

* Existing v8-stability.log (undated 10:58:08–11:31:07) contains 120 pairs. Both routes returned 200 in 102 pairs and 503 in 17. One pair returned direct 200 and proxied 503.
* gullygroom-stability.csv (19 December 2026, 19:13:20–21:37:42) contains 110 observations per route. Direct 200/503/000 totals were 104/2/4 and proxied 103/2/5. Treat 000 as no HTTP result. Proxied failures at 21:07:57 and 21:08:14 took 3.422010 and 1.306625 seconds. Direct failures at 21:07:58 and 21:08:14 took 0.338937 and 0.277107 seconds. Both recovered by 21:08:32. Time zone, paths, bodies, headers and request IDs are missing. The dated incident predates the deployment below.
* The direct failures rule out a Worker-only explanation for all failures. Later actuator UP and matching directory data establish recovery at sample time. They cannot identify the failing layer. No matching AppSail execution logs or correlation IDs were available. Never associate a local test ID with these requests.
* nginx-zoho.conf lines 24–28 and 45 onward map upstream 502/504 to 503 with UNAVAILABLE and Retry-After 5. Direct subsecond failures cannot have exhausted the configured 25-second read timeout. An immediate refusal, instance transition, gateway rejection or application 503 remains possible. Access logging lacks a correlation ID. Production readiness includes DB and Redis. Hikari acquisition limit 5 seconds and Redis connect/command limits 2 seconds are ceilings, not measured durations.

Read-only Catalyst Development metadata for gullygroom-backend shows a successful custom runtime deployment 2026-12-20T17:14:05.749Z, memory 2048 MB, disk 1024 MB, port 9000. No immutable source or image identifier was returned. The deployment workspace catalyst.json references zoho-v9. Local image sha256:9baa40a1825cffadf0c7f7b0a44ae73fa4669cb671d4906832488fca75ec700d created 16:56:16 UTC has JAR label e2a25eed5c17ba1916745b8f3cd28399c9e4fecf075386c5d081b3b409c44050 matching the gg-booking JAR written 16:55:51 UTC. Its clean tracked checkout at 32439ea4eadf7cc4a8355fd2797ecc38619f8d7c is a candidate only. Obtain the deployment archive manifest and immutable build mapping for both the incident and current deployment. Do not assume the integrated V27 branch is live.

## Latency and routing

Reused three successful samples per route. Direct mean 1456.667 ms, proxied mean 2274.361 ms, difference 817.694 ms. This small sample includes the entire route. It cannot isolate Worker CPU, calculate representative p95 or quantify database time. CDG/MRS and both IP families reaching MRS describe observed edge routing only. No Worker source or deployed configuration was available for inspection. Keep /api/v1/health protected (401) and use /actuator/health for interpreting the supplied health evidence.

Evidence needed from existing telemetry, before changing infrastructure

1. Establish observer time zone. Match both failure windows and nearby successes to [AppSail instance logs](https://docs.catalyst.zoho.com/en/serverless/help/appsail/console/instances/), revision, instance ID, lifecycle and readiness transitions. Compare gateway response body signature, Nginx upstream status/connect/header/response times, stderr and Spring CorrelationIdFilter X-Correlation-Id where recorded. Missing Spring IDs alone cannot prove gateway failure.
2. Match CF-Ray and UTC to [Worker logs](https://developers.cloudflare.com/workers/observability/logs/workers-logs/) and [subrequests](https://developers.cloudflare.com/logs/faq/worker-subrequests/). Inspect script revision, target host, path/query, redirects, retries, response status translation, forwarding of authentication, cookies, CSRF and unaltered signed request bodies. Check for multiple upstream fetches. Never log credentials, bodies or personal data.
3. For matching backend spans separate pool acquisition, transaction setup/commit, SQL elapsed per normalized statement, Redis command durations/counts and application time. Compare warm/cold and success/failure per revision. No such hosted spans were available. The anonymous directory handler has no explicit Redis call and VisitLimits applies to POST. Global filters or health checks may still access Redis.

## Local correction and verification

ShopRepository now projects city, locality and coordinates from the existing one-to-one address join. RatedDiscovery hydrates ranked IDs with those fields and retains rank order. ShopPublicService drops the redundant full address fetch. The older candidate source also rereads addresses but lacks the newer ratings paths. No API, isolation level, cache, security, booking or V1–V27 migration changes.

OperationsTest directoryCoverAndPagination and reviewProofAndConsumption ran with disposable databases. PostgreSQL 17 before and after each passed 2/2. PostgreSQL 18 final passed 2/2 including additional coordinate and filtering assertions. Each run had zero failures, errors or skips. The extra final assertions were run on 18 only. Existing broader acceptance remains historical evidence.

Compared Hibernate SELECT and JDBC prepared statement executions once each in the PostgreSQL 17 before/after logs. With mocked covers, 100 and 500 salons, five ratings per salon and 50 rows per page, all 12 full pages per path eliminated one SELECT.

| Path | Before | After | Remaining work |
|---|---:|---:|---|
| Standard | 6 | 5 | page with address, count, amenities, ratings, covers |
| Ranked | 7 | 6 | count, ranked IDs, hydration with address, amenities, ratings, covers |

Short standard pages may omit count, empty pages stop early and disabled media can omit covers. Sequential statement counts exclude transaction protocol traffic and do not measure hosted latency. The fix does not establish a 503 resolution.

Targeted reproduction from gullygroom_backend with local Docker and cached Maven dependencies

    .\mvnw.cmd -o -ntp '-Dtest=OperationsTest#directoryCoverAndPagination+reviewProofAndConsumption' test
    .\mvnw.cmd -o -ntp '-Drc.pg18=true' '-Dtest=OperationsTest#directoryCoverAndPagination+reviewProofAndConsumption' test

## Placement decision

Owner confirms AppSail India. Exact compute region and network adjacency remain unknown. Configured direct PostgreSQL endpoint matched read-only Neon PostgreSQL 18 metadata in AWS us-east-1, Northern Virginia. [Neon regions](https://neon.com/docs/introduction/regions) list Singapore but no Indian region. Redis configuration matches Upstash. Obtain the primary and read regions from its console before estimating distance. A hostname cannot establish region.

Illustrative USD per month for data services only, excluding transfer, tax, additional backups and compute hosting. Verify current regional quotes and availability before any purchase. No Indian application-to-database latency measurements are available.

* Reference only. [Neon Launch](https://neon.com/pricing) at 0.25 CU for 730 hours at $0.106/CU-hour plus 1 GB at $0.35 yields $19.70. [Upstash PAYG](https://upstash.com/pricing/redis) at one million commands adds $2. Total $21.70 is illustrative, not the current bill.
* [Supabase Mumbai](https://supabase.com/docs/guides/platform/regions) [Pro](https://supabase.com/pricing) from $25 plus [Upstash Mumbai primary](https://upstash.com/docs/redis/features/globaldatabase) at the example volume gives $27. Alternatively [Redis Cloud Mumbai](https://redis.io/docs/latest/operate/rc/supported-regions/) [from $5](https://redis.io/pricing/) gives a provisional $30 floor. Confirm exact plan, TLS, durability, failure recovery, PostgreSQL 18 and btree_gist availability. Reject a downgrade.
* [DigitalOcean Bengaluru BLR1](https://docs.digitalocean.com/platform/regional-availability/) offers a candidate pairing with documented [PostgreSQL 18](https://docs.digitalocean.com/products/databases/postgresql/details/limits/) and [btree_gist](https://docs.digitalocean.com/products/databases/postgresql/details/supported-extensions/). [PostgreSQL](https://docs.digitalocean.com/products/databases/postgresql/details/pricing/) and [Valkey](https://docs.digitalocean.com/products/databases/valkey/details/pricing/) start near $15 each single-node. $30 does not buy HA. PostgreSQL with standby starts around $60 before key-value costs. Valkey adds compatibility work for Redis scripts, TTL, concurrency, rate limits, session revocation and persistence.

Retain current placement pending traces. Prioritize an Indian region matching actual compute, preferably same cloud and private networking. Compare Mumbai and Bengaluru using authorized backend measurements, monthly utilization, restore tests and failover objectives. Migration gates include disposable populated restore, Flyway V1–V27 checksum validation, V4 btree_gist, exclusion constraints, advisory locks, transaction isolation, concurrent bookings and rollback rehearsal without losing writes. For nationwide growth keep one authoritative booking writer close to compute and measure regional client paths separately. Avoid new caches or distributed writes as a latency workaround.
