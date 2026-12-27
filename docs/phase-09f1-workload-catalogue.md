# Phase 09F.1 synthetic workload catalogue

These are **proposed synthetic mixes**, not observed user traffic. Route paths below come from current controllers. Run read routes independently before combining them. Do not benchmark mutation throughput against a repeatedly reused booking/payment ID; each mutation needs a unique synthetic fixture or a deliberately documented idempotency replay. Actual security limits remain enabled.

| ID | Route or worker from source | Actor / prerequisite | Expected result and cleanup |
| --- | --- | --- | --- |
| PUB-LIST | `GET /api/v1/shops?size=20` | Public; 100/1,000 shops | 200 and stable page contract; no mutation. |
| PUB-NAME | `GET /api/v1/shops?q=Common&size=20` | Public; common-name fixture | 200; record match total. |
| PUB-CITY | `GET /api/v1/shops?city=Pune&size=20` | Public; three-city fixture | 200; record city scope. |
| PUB-RATED | `GET /api/v1/shops?minimumRating=2&size=20` | Public; review fixture | 200; preserve 70/700 rated totals and 9 normal-page SQL executions in comparable MockMvc protocol. |
| PUB-PAGE | `GET /api/v1/shops?minimumRating=2&size=20&page=100` | Public; same fixture | 200 empty page with correct total. |
| PUB-DETAIL | `GET /api/v1/shops/phase09a-1` | Public; active slug | 200 visible details. |
| PUB-SERVICE | `GET /api/v1/shops/phase09a-1/services` | Public; booking-ready shop | 200 services; no private data. |
| PUB-AMENITY | `GET /api/v1/amenities` | Public | 200 bounded list. |
| PUB-REVIEW | `GET /api/v1/shops/phase09a-1/reviews` | Public; reviews | 200 summary and page. |
| CUST-ME | `GET /api/v1/users/me` | Customer JWT with live refresh session | 200; after logout-all same access token must fail immediately. |
| CUST-HISTORY | `GET /api/v1/visits?owner=false` | Customer with deterministic 1,000-visit history for worst-case profile | 200 own rows only; no mutation. |
| CUST-FAV | `GET /api/v1/favourites` | Customer with own saved salon | 200 own entries; foreign account denied where relevant. |
| CUST-NOTIFY | `GET /api/v1/notifications/page` | Customer with synthetic inbox | 200 own page. |
| BOOK-OPTIONS | `GET /api/v1/visits/options?slug=phase09a-1` | Customer; staff/chair/hours/service | 200 current options; no availability cache. |
| BOOK-QUOTE | `POST /api/v1/visits/quote` | Customer; valid future slot and existing Phase 09A request DTO | 200 quote; cap repetitions below actual principal limit. |
| BOOK-HOLD | `POST /api/v1/visits` | Unique clean customer/slot/idempotency key per successful hold | One accepted hold; verify DB then clean disposable fixture. Conflict workload uses two customers for one slot; exactly one wins. |
| BOOK-EXPIRY | `VisitExpiry.release` | Synthetic overdue hold | Correct terminal state and availability; run as separate worker scenario. |
| OWNER-STAFF | `GET /api/v1/owner/shops/{shop}/staff` | Owner of that shop | 200 own shop; foreign shop denial. |
| OWNER-READY | `GET /api/v1/visits/readiness/{shop}/details` | Owner of that shop | 200 current readiness; foreign shop denial. |
| STAFF-MEMBER | `GET /api/v1/staff/memberships` | Current STAFF role and active membership | 200 scoped memberships; changed CUSTOMER role cannot retain staff privilege. |
| ADMIN-MON | `GET /api/v1/admin/monitoring` | Active administrator with required MFA/session | 200 protected monitoring projection; non-admin denied. No MFA-protected mutation in throughput mix. |
| JOB-IDLE | `AdminMfaReplacementCleanup`, `MediaLibrary.scheduleCleanup`, `OfferCampaigns.releaseExpired`, `RefundQueue.dispatch`, `Retention.dispatch`, `SalonOffers` expiry, `VerificationDocuments` purge/reconcile, `VisitExpiry.release`, `VisitNotifications.send` | No eligible records; provider adapters mocked/disabled as appropriate | Capture executions, SQL, pool occupancy, CPU and heap; no provider call. |
| JOB-ACTIVE | Same workers, separately with bounded eligible synthetic records | Mocked providers only; preserve claims and defaults | Capture batch duration/queries and assert single claim, REVIEW, expiry and notification behavior; clean disposable data. |

The ten default fixed-delay schedules imply a **theoretical** ceiling of 27,648 invocations/day per continuously active instance. This is not measured execution or SQL volume. Do not alter schedules, limits or provider retry behavior.

## Proposed mixes

Weights are percentages of **attempted business requests** and sum to 100 per mix; expected rejections are tracked separately. Use a deterministic route chooser seed (proposed `911`) and record its version. Start closed-loop with each worker issuing a next request after the prior response; open-loop arrival modeling requires a separately documented rate and enough headroom. Per route: five warm-ups and 30 measured reads where quota permits; quote at most 24. A mixed run can propose 120 attempts with 5-minute maximum, but must reduce counts to stay below *current* route/principal/IP limits and host headroom. Verify exact rate rules before execution.

| Mix | Route weights | Prerequisites | Mutation handling |
| --- | --- | --- | --- |
| Discovery-heavy | PUB-LIST 25; PUB-NAME 15; PUB-CITY 15; PUB-RATED 20; PUB-DETAIL 10; PUB-SERVICE 10; PUB-REVIEW 5 | Public fixture and separate test IPs within configured quota | None. |
| Authenticated browsing | CUST-ME 20; CUST-HISTORY 30; CUST-FAV 15; CUST-NOTIFY 15; BOOK-OPTIONS 20 | Live synthetic session and history fixture | None. |
| Booking-heavy | BOOK-OPTIONS 30; BOOK-QUOTE 30; BOOK-HOLD 20; CUST-HISTORY 20 | Fresh slot/customer per hold; quote limit validated | Separate success/conflict subruns and cleanup. |
| Background overlap | PUB-LIST 30; CUST-HISTORY 20; BOOK-OPTIONS 20; BOOK-QUOTE 20; ADMIN-MON 10 | Authorized actors; one bounded JOB-IDLE or JOB-ACTIVE worker at a time | Mocked worker effects inspected separately. |
| Marketplace mixed | PUB-LIST 15; PUB-RATED 10; PUB-DETAIL 10; PUB-SERVICE 10; CUST-ME 10; CUST-HISTORY 10; BOOK-OPTIONS 10; BOOK-QUOTE 10; OWNER-STAFF 5; OWNER-READY 5; STAFF-MEMBER 3; ADMIN-MON 2 | Separate public/customer/owner/staff/admin principals and rate budgets | Read/quote only; hold and finance stay separate correctness subruns. |

Execute sequential, then 2 and 4 concurrent workers only after each stage is clean; 8 is conditional on resources. Record warm-up separately from samples. Expected statuses: 2xx for valid requests; deliberate 401/403 for revoked/foreign actors, 409 or documented business conflict for booking contention, 429 for deliberate quota checks. Unexpected 4xx, all 5xx and connection timeouts are failures. Never count 429 as successful business throughput. Do not manufacture identities or IPs to evade rate limits; multiple synthetic actors must model genuine distinct users. The Phase 09A sample used reserved IPs while keeping the limiter enabled.

Correctness subruns reuse `OperationsTest` booking races, payment/webhook/refund/settlement tests and auth/MFA tests. Financial provider traffic stays mocked. Check persisted visit/ledger/refund state after load; latency alone cannot establish acceptance.
