# Phase 08A — API abuse protection

Local implementation status: **targeted tests passing; hosted edge configuration pending**. Production readiness remains blocked. Phase 07 checkpoint `0e949aa989a4da5e6d19cf03303d7f65abd8a32b` and its hosted acceptance boundaries are unchanged.

## Existing controls and confirmed gaps

| Protection | Classification before Phase 08A | Evidence |
| --- | --- | --- |
| Login, registration, OTP send/verify, refresh, forgot password | IMPLEMENTED_AND_TESTED | `AuthService` uses atomic `RedisRateLimiter`; `JwtAndRateLimitIntegrationTest` checks 429, Retry-After and Redis failure. |
| Admin MFA verification and replacement | IMPLEMENTED_AND_TESTED | `AdminMfaService` checks dual IP/user quotas; Phase 07 tests cover replacement. |
| Booking mutations | IMPLEMENTED_AND_TESTED | `VisitLimits` checks a per-user Redis booking quota on POST; `VisitLimitsTest` verifies the hold boundary calls it before controller work. |
| Public catalog, slot lookup, password reset completion, payment verify, finance posts | CONFIRMED_GAP | No dedicated quota at these request boundaries. |
| JSON, multipart and forwarded-header ingress | CONFIRMED_GAP | No JSON byte ceiling; default multipart settings; framework accepted forwarded metadata without a verified proxy topology. |
| CDN/WAF and volumetric DDoS protection | EXTERNAL_CONFIGURATION_REQUIRED | Actual edge controls and Catalyst forwarding topology are not established by repository configuration. |

The Redis limiter is a Lua fixed-window increment with TTL. It returns 429 and a rounded-up `Retry-After`; Redis data access failure returns 503 before protected work. Production readiness includes Redis. CSRF, JWT authorization, account status, role checks and Razorpay webhook signature verification remain in their existing layers.

## Protection matrix

Quotas are per key and window; all numeric defaults can be changed by the `RATE_LIMIT_*` environment variables in `application.yml`. A Redis outage gives 503 for every listed quota. An exceeded quota gives 429 with `Retry-After`. Rejected requests do not enter controller logic.

| Endpoint group / caller | Existing control | Abuse scenario | Key and quota | Response / test |
| --- | --- | --- | --- | --- |
| Login and registration / anonymous | Redis dual IP and normalized identity | Guessing, mass signup | Login 10/300s; register 5/300s | 429/503; existing integration test |
| Password reset and email verification / anonymous | Forgot password and OTP quotas, token validation | Enumeration, token guesses | Forgot 5/600s; OTP send 5/600s, verify 10/300s; reset completion IP 10/300s | 429/503; `ApiAbuseLimitsTest` checks completion quota selection |
| MFA verify and replacement / authenticated | Redis dual IP/user quota, challenge checks | OTP guessing, credential replacement | Existing `admin-mfa*` rules, per IP and user | 429/503; Phase 07 tests |
| Catalog / anonymous | Public allowlist | Scraping or expensive reads | Resolved IP, 120/60s | 429/503; `ApiAbuseLimitsTest` |
| Slot lookup / authenticated | JWT and booking rules | Availability scraping | Principal, 30/60s | 429/503; `ApiAbuseLimitsTest` |
| Holds and booking mutations / authenticated | Existing booking quota | Slot hoarding, mutation bursts | Existing principal, 40/60s | 429/503; `VisitLimitsTest` checks pre-controller quota selection |
| Payment verify / authenticated | JWT, ownership, provider signature | Repeated provider fetch | Principal, 15/300s | 429/503; `ApiAbuseLimitsTest` |
| Refund/settlement admin posts / admin | Admin role and financial business checks | Expensive repeated operations | Principal, 20/60s | 429/503; `ApiAbuseLimitsTest` checks quota selection, existing `AdminMfaSecurityTest` preserves MFA role behavior |
| Uploads / authenticated | Existing media size, type and usage checks | Large or repeated upload | Principal, 10/300s on media posts; 5 MB ingress for tracked AppSail upload locations | 429/413/503; binary 413 unit test; no inbound multipart route exists |
| Webhook / provider | Razorpay signature, event dedupe, 262144-byte payload validation | Forged or repeated callbacks | No customer IP quota | Existing signature response; exemption unit test |

## Implemented request and proxy boundaries

`RequestBodyLimitFilter` reads at most the configured byte limit plus one for JSON (default 1 MiB) and octet-stream (default 6,000,000 bytes), then replays the bounded body to MVC. It uses 262144 bytes for the visit webhook. Oversize returns 413 before controller mutation. Servlet multipart defaults are now 6 MB per file and 7 MB per request; Tomcat form post is 1 MB and request headers 16 KB. The tracked AppSail nginx retains its stricter 5,000,000-byte upload ingress and its default 1 MB elsewhere. Chunked JSON is subject to the same byte check. The expensive visit-list offset is capped at configurable page 1000 (50 rows per page) and returns 400 before database work above that page.

Framework forwarded-header rewriting is disabled. `TrustedProxyIpResolver` accepts a forwarded chain only when the immediate TCP peer matches a configured literal/CIDR, validates IP literals and walks from right to left to the first untrusted hop. The tracked AppSail nginx now replaces caller-supplied `X-Forwarded-For` with `$remote_addr` and clears `Forwarded` and `X-Real-IP`. This gives the app the address of the peer reaching nginx; whether Catalyst's outer edge forwards the original customer address is unverified. Do not expand `TRUSTED_PROXY_IPS` or accept outer-edge forwarding until the Catalyst hop list and overwrite behavior are verified.

## Hosting requirements and limitations

The identified deployment is customer Slate plus Catalyst AppSail with tracked nginx forwarding to loopback Tomcat. Before hosted acceptance, verify the actual Slate API proxy and Catalyst edge path, then configure edge/CDN WAF and network DDoS controls for those origins. Apply request body and header ceilings at that edge, preserve webhook provider delivery and retries, and only then set any trusted proxy networks. Restrict direct AppSail access if the edge is intended as the sole ingress. Confirm TLS/HTTPS enforcement and proxy throttling in the actual hosted configuration. No live settings were changed. Spring rate limits cannot absorb volumetric attacks before traffic reaches AppSail.

Current implementation does not add a distributed in-flight concurrency semaphore. Fixed-window quotas may permit bursts at window boundaries; the nginx worker and Spring/DB pools still need hosted load evidence before choosing a concurrency ceiling. There is no inbound multipart controller in the current code; media uploads use JSON tickets and octet-stream finish requests, so an oversized multipart endpoint test is not applicable. Multipart and form limits are defensive servlet configuration for any later route. The JSON and octet filter enforces an application byte ceiling. The Redis pause/unpause integration test verifies fail-closed and recovery with the same limiter and a real isolated Redis Testcontainer. A full slot-hold exhaustion scenario remains outside this targeted request-boundary suite.

## Local verification and exit criteria

| Command | Tests | Failures | Errors | Skipped | Result |
| --- | ---: | ---: | ---: | ---: | --- |
| `mvn -q '-Dtest=TrustedProxyIpResolverTest,ApiAbuseLimitsTest,RequestBodyLimitFilterTest,RedisRateLimiterRecoveryTest,VisitPageLimitTest' -DforkCount=0 test` | 16 | 0 | 0 | 0 | PASS |
| `mvn -q '-Dtest=VisitLimitsTest' -DforkCount=0 test` | 1 | 0 | 0 | 0 | PASS; initial test fixture compile failure corrected |
| `mvn -q '-Dtest=JwtAndRateLimitIntegrationTest' -DforkCount=0 test` | 7 | 0 | 0 | 0 | PASS; MockMvc and Redis/PostgreSQL Testcontainers, including live Redis pause/recovery |
| `mvn -q '-Dtest=JwtAndRateLimitIntegrationTest,AdminMfaSecurityTest' -DforkCount=0 test` (before final two integration cases) | 9 | 0 | 0 | 0 | PASS |
| `mvn -q -DskipTests package` | — | — | — | — | PASS; backend package built |
| `git diff --check` | — | — | — | — | PASS |
| Targeted `rg` credential-pattern scan of changed security files, nginx and this report | — | — | — | — | PASS; no matches |

An initial sandboxed Maven attempt could not fetch the Spring Boot parent POM; an approved Maven execution resolved dependencies. Two new test fixtures were corrected after failing runs. The later commands above passed. Local Phase 08A code and targeted verification are complete, with hosted edge configuration explicitly remaining. Hosted financial acceptance, synthetic administrator cleanup and normal forked CI verification remain pending Phase 07 boundaries.
