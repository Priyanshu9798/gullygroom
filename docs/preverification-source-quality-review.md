# Pre-verification source quality and feature completion review

**Approved feature follow-up:** PV.2-PV.7 and final source preparation are recorded in [the feature report](preverification-feature-completion.md) and [unexecuted ledger](preverification-feature-test-ledger.csv). This source work does not change the acceptance or production-blocker counts below.

**Financial disclosure finding:** Before the final source batch, customer quote/slots serialized internal commission, platform revenue and policy settings; the customer appointment list selected commission and revenue columns. The approved `CustomerQuote` projection and customer-specific list columns remove that exposure in prepared source. Android static review at `Priyanshu9798/gullygroom-app@c3288aa22fb57fff944c3c84144354e0a3e615b8` found a defaulted `commissionPaise` DTO field and no direct usage, but did not establish runtime compatibility. Customer/owner/staff HTTP, Android deserialization and role-specific serialization tests remain unexecuted. Internal financial calculations and authorized owner/admin access are unchanged. STAFF retains its existing list contract pending separate permission review.

**Source review only; no BE.3-BE.7 acceptance or BE.8 execution.** Baseline: 2ffe5141dbc73c252c30399ec8da106ddefb67e8; development branch: feature/preverification-source-quality. The 62 register entries and 33 production blockers retain their existing statuses.

## Outstanding-item classification

Each entry has one primary classification. Mixed entries retain every outstanding requirement; this table does not close or downgrade any gate.

| ID | Current status | Primary classification | Source basis / next evidence |
| --- | --- | --- | --- |
| GG-OUT-001 | UNVERIFIED | Pending runtime verification | JWT and refresh sessions: Hosted end-to-end evidence |
| GG-OUT-002 | PARTIAL | Pending runtime verification | Customer owner staff routes: Remaining route matrix and negative evidence |
| GG-OUT-003 | PARTIAL | Pending runtime verification | Customer owner admin request DTOs: Uncovered DTO field matrix |
| GG-OUT-004 | DEFERRED | Hosted infrastructure acceptance | Hosted admin account and MFA: Hosted MFA flow and cleanup audit |
| GG-OUT-005 | UNVERIFIED | Hosted infrastructure acceptance | Catalyst edge and proxy: Hosted edge configuration and traffic evidence |
| GG-OUT-006 | PARTIAL | Hosted infrastructure acceptance | Container images and dependencies: Built-image scan and current inventory |
| GG-OUT-007 | PARTIAL | Missing approved implementation | Workflows wrapper and artifacts: CI run secret scope artifact integrity and reviewed checksum |
| GG-OUT-008 | PARTIAL | Pending runtime verification | Bookings and worker recovery: Process restart full DB outage and scaled load |
| GG-OUT-009 | PARTIAL | Hosted infrastructure acceptance | Financial workers: Provider reconciliation and real test-mode outcomes |
| GG-OUT-010 | DEFERRED | Hosted infrastructure acceptance | Phase 07 acceptance: End-to-end hosted test-mode evidence |
| GG-OUT-011 | UNVERIFIED | Hosted infrastructure acceptance | Cloudinary and Stratus: Hosted provider policy and URL behavior |
| GG-OUT-012 | PARTIAL | Requires owner decision | Booking payment webhook jobs: Outcome duration last-success backlog metrics |
| GG-OUT-013 | PARTIAL | Requires owner decision | Security Redis: Command latency memory eviction metrics and alert delivery |
| GG-OUT-014 | DEFERRED | Hosted infrastructure acceptance | Operations channel: Real delivery and incident exercise |
| GG-OUT-015 | PARTIAL | Missing approved implementation | PostgreSQL backups: Hosted schedule encrypted offsite retention and missed-backup alerts |
| GG-OUT-016 | PARTIAL | Hosted infrastructure acceptance | Database auth and workers: Hosted timing session invalidation key rotation privileged review |
| GG-OUT-017 | DEFERRED | Hosted infrastructure acceptance | Provider objects and journals: Provider and object inventory rehearsal |
| GG-OUT-018 | BLOCKED | Pending runtime verification | Chrome and Edge runtime: Working isolated trace capture and reproducible browser diagnostics |
| GG-OUT-019 | BLOCKED | Pending runtime verification | Customer and admin routes: Actual browser route network waterfall cold/warm transfer chair GLB request LCP ... |
| GG-OUT-020 | BLOCKED | Pending runtime verification | Queries and responsive images: Actual live listing request waterfall responsive image selection and navigat... |
| GG-OUT-021 | OPEN | Code quality debt | Administrator lint: Clean lint run |
| GG-OUT-022 | BLOCKED | Pending runtime verification | JVM heap: Measure max committed used and post-GC heap results |
| GG-OUT-023 | BLOCKED | Pending runtime verification | Native memory: Measure metaspace code cache buffers stacks and process RSS results |
| GG-OUT-024 | BLOCKED | Pending runtime verification | Garbage collection: Measure pause count duration allocation and post-GC occupancy results |
| GG-OUT-025 | BLOCKED | Pending runtime verification | Application startup: Measure JVM context Flyway Redis HTTP listen readiness and first request results |
| GG-OUT-026 | BLOCKED | Pending runtime verification | Hikari utilization: Measure active idle total pending and peak pool use results |
| GG-OUT-027 | BLOCKED | Pending runtime verification | Connection acquisition: Measure acquisition latency and timeout under bounded load results |
| GG-OUT-028 | BLOCKED | Pending runtime verification | Transaction holding time: Measure JDBC usage transaction duration and lock waits results |
| GG-OUT-029 | BLOCKED | Pending runtime verification | Redis command latency: Measure local security command RTT and timeout rates results |
| GG-OUT-030 | BLOCKED | Pending runtime verification | Redis memory and commands: Measure connection count memory command volume and eviction results |
| GG-OUT-031 | BLOCKED | Pending runtime verification | Idle jobs: Measure per-job idle SQL and connection cost results |
| GG-OUT-032 | BLOCKED | Pending runtime verification | Active jobs: Measure bounded active batch CPU query and provider-mock cost results |
| GG-OUT-033 | BLOCKED | Pending runtime verification | Virtual threads: Measure carrier usage thread count and pinning under blocking paths results |
| GG-OUT-034 | BLOCKED | Pending runtime verification | Request concurrency: Measure sequential and 2/4-worker latency throughput errors CPU results |
| GG-OUT-035 | BLOCKED | Pending runtime verification | Container resource use: Measure exact image peak memory CPU startup and nginx overhead results |
| GG-OUT-036 | BLOCKED | Pending runtime verification | Before and after: Establish same-condition backend baseline before tuning results |
| GG-OUT-037 | UNVERIFIED | Pending runtime verification | Hosted JVM settings: Verify deployed image flags memory CPU connection mode and cold start results |
| GG-OUT-038 | UNVERIFIED | Hosted infrastructure acceptance | Provider accounts: Account entitlements and actual usage |
| GG-OUT-039 | PARTIAL | Pending runtime verification | Customer and admin UX: Browser responsive visual accessibility and performance acceptance; asset rights; br... |
| GG-OUT-040 | OPEN | Pending runtime verification | Entire deployment: Integrated hosted acceptance and rollback evidence |
| GG-OUT-041 | CONDITIONAL | Optional product enhancement | Public Redis caching: New traffic and safe isolation evidence |
| GG-OUT-042 | CONDITIONAL | Optional product enhancement | Caffeine cache: Measured DB savings and JVM headroom |
| GG-OUT-043 | CONDITIONAL | Optional product enhancement | Additional Redis instance: Measured benefit and separate cost decision |
| GG-OUT-044 | CONDITIONAL | Optional product enhancement | New media variant pipeline: Browser image savings and visual quality proof |
| GG-OUT-045 | CONDITIONAL | Optional product enhancement | Alternative storage architecture: Provider cost/performance and security case |
| GG-OUT-046 | CONDITIONAL | Optional product enhancement | Independent booking service: Measured extraction case and transaction/recovery design |
| GG-OUT-047 | CONDITIONAL | Optional product enhancement | Paid infrastructure: Account-specific need and cost approval |
| GG-OUT-048 | OPEN | Pending runtime verification | Customer owner staff and administrator journeys: Browser keyboard screen-reader focus contrast reflow touch... |
| GG-OUT-049 | OPEN | Pending runtime verification | Customer homepage desktop/mobile plus later approved workspace screens: Rendered desktop 1440/1024 and mobi... |
| GG-OUT-050 | PARTIAL | Requires owner decision | Optional 3D chair enhancement: GLB distribution rights and browser transfer frame GPU memory accessibility ... |
| GG-OUT-051 | BLOCKED | Requires owner decision | Chair GLB and editorial photography: Chair GLB ownership or distribution license plus existing editorial ph... |
| GG-OUT-052 | PARTIAL | Pending runtime verification | Customer owner staff admin workspaces: Desktop and mobile screenshots plus keyboard touch and connected-rol... |
| GG-OUT-053 | PARTIAL | Pending runtime verification | Live customer booking UI: Connected eight-width browser and refresh recovery evidence |
| GG-OUT-054 | PARTIAL | Pending runtime verification | Customer payment and status presentation: Connected delayed payment late capture refund and browser UX evid... |
| GG-OUT-055 | BLOCKED | Pending runtime verification | Local JVM PostgreSQL Redis Flyway and health: Context Flyway Hikari Redis readiness and shutdown pass on is... |
| GG-OUT-056 | PARTIAL | Pending runtime verification | Booking email recipient role check: Role-changed or unrelated user receives no scoped notification |
| GG-OUT-057 | OPEN | Pending runtime verification | Favourite salon and administrator offer messaging: Draft expired opted-out removed-favourite and ineligible... |
| GG-OUT-058 | PARTIAL | Pending runtime verification | Manually entered staff invitation code: Six-digit leading-zero code expires throttles and consumes once |
| GG-OUT-059 | PARTIAL | Pending runtime verification | Account booking owner staff admin email templates: Each approved event has accurate safe role copy and plai... |
| GG-OUT-060 | PARTIAL | Confirmed source defect | Payment refund settlement dispute messaging: No duplicate or premature success; REVIEW and exception state ... |
| GG-OUT-061 | PARTIAL | Pending runtime verification | Email worker and operational visibility: Bounded recovery and alert evidence without unbounded sends |
| GG-OUT-062 | BLOCKED | Pending runtime verification | All mapped API routes: All supported routes have documented success and negative authorization evidence |

**Classification total: 62.** Code quality debt: 1, Confirmed source defect: 1, Hosted infrastructure acceptance: 10, Missing approved implementation: 2, Optional product enhancement: 7, Pending runtime verification: 37, Requires owner decision: 4.

## Prioritized work and evidence

1. **Approved source fix, prepared:** `FinanceDashboard.jsx` previously fetched only `/notifications?before=0`. The backend `BookingInbox.page` returns at most 20 rows plus `more`; the final row ID is the next `before` cursor. The development branch prepares an administrator-scoped infinite query, deduplicated visible rows, load-more state, retry, and read invalidation. Three focused frontend methods are prepared but **not executed**. GG-OUT-060 stays PARTIAL because V57, recipient, delivery, financial and connected acceptance are still open.
2. **Booking policy contract decision:** `CancellationPolicyService.effective(shop)` holds authoritative `freeBeforeMinutes`, `lateDeductionPaise` and revision, but the observed `/api/v1/admin/cancellation-policy` surface is ADMIN-only and the customer booking options response has no authoritative policy text or revision. The review screen currently has an acknowledgement only. Do not call the admin endpoint from the customer app. Propose a customer-safe policy projection or quote-bound policy disclosure, including revision and effective timing, for approval before changing the API or displaying financial promises.
3. **BE.7 incident interface decision:** `GET /admin/finance/reconciliation/incidents?limit=&beforeId=` provides ID, visit, payment, kind, status, opened/resolved timestamps, settlement-recorded and refund/dispute blockers; `POST /admin/finance/reconciliation/incidents/{id}/resolve` requires current ADMIN authority and fresh MFA and only resolves with a matching settlement row. The dedicated UI is not an original approved BE.7 requirement. See the separate interface proposal below; no UI code is prepared.
4. **Source quality:** The historical administrator lint debt is 52 formatting errors and two warnings, recorded in Phase 09C; a new full lint run was avoided on this low-memory machine, so the current exact count is **not reverified**. `HomeChairStage.jsx` captured `visible` and `reducedMotion` in a model-initialization effect whose dependency list only contained `progress`. The prepared ref synchronization removes that stale capture without reloading the GLB on each visibility or motion toggle. Browser, lint and focused regression evidence remain pending. The customer app shell has an error boundary; no administrator app-level error boundary was found by source search, so its route failure handling needs a focused follow-up. Duplicate components, obsolete request cancellation, unhandled API errors, labels, focus and response-shape assumptions need route-specific review before broad edits.
5. **Second laptop:** V52-V58 fresh/upgrade migration, backend tests, connected HTTP roles, payment/refund/settlement incident failures, email crash gaps, frontend/browser acceptance and provider isolation remain unexecuted. Do not turn a prepared test into a passing method. BE.8 is planning only.

## Financial experience and current contract

Customer notifications already display optional `amount_paise` for verified payment and refund events, and link to the authorized appointment. The booking status UI distinguishes pending/verification/confirmed states. A dedicated payment detail or ordered payment/refund timeline would need a customer-scoped server read containing authoritative attempt/refund states, references, timestamps and deadlines; the current inbox row is a notice, not a full financial ledger. Keep receipts informational; no tax invoice or bank/payment-method claim is available from the observed contract.

The owner notification screen already renders the `GET /notifications/settlement-digests` rows: salon, prior-day date, completed and processing counts/paise, failed/reversed counts and read state, with an owner-scoped read action. Its one-page display and owner-dashboard link are not detailed settlement history. The backend list returns only 20 rows with `more`; a future UI-only pagination enhancement can use `before` and last ID. A detailed owner settlement history needs a scoped API contract and financial authority review. The administrator `GET /admin/finance/settlements` list is not an owner endpoint.

## Proposed administrator incident interface — approval required

Add a distinct section to the protected finance workspace: status tabs for OPEN and RESOLVED, bounded cursor loading, incident age calculated from `opened_at`, visit reference, settlement-recorded indicator, and refund/dispute blocking badges. Show only fields returned by the existing endpoint; no inferred payout amount or provider state. An OPEN row can offer **Recheck and resolve** only after the authorized administrator has run the existing guarded reconciliation action and the API reports a matching settlement. The resolution request uses the existing endpoint; a fresh MFA challenge and 409 conflict remain visible, not bypassed. Include empty, loading, retry, stale-state and inaccessible states. Confirm whether to expose payment identifiers to administrators in this view and whether resolved history needs retention/pagination policy before implementation. No UI code, settlement insertion, payout, refund or REVIEW-email release is approved by this proposal.

## Metrics proposal — approval required

Use low-cardinality Micrometer counters and timers only, with bounded enumerated `outcome`, `job` and `reason` tags: `gg.booking.transition.total{outcome}`, `gg.payment.verification.total{outcome}`, `gg.refund.dispatch.total{outcome}`, `gg.notification.delivery.total{channel,outcome}`, `gg.job.run.seconds{job,outcome}` and `gg.job.last_success.epoch_seconds{job}`. Use read-only gauges for `gg.refund.review.count`, `gg.refund.review.oldest_seconds`, `gg.settlement.incident.open.count`, `gg.settlement.incident.oldest_seconds`, `gg.notification.review.count`, `gg.notification.pending.oldest_seconds`. Existing protected monitoring already computes several backlog counts/ages but does not establish uniform exported business/job metrics. Define exactly which authoritative transition increments each counter, avoid counting retries as new financial outcomes, and bound database gauge refresh to avoid a query on every scrape. Never tag user, salon, visit, payment, recipient, exception text or provider reference. Verify scrape access and overhead on the second laptop before choosing alert thresholds or channels.

## Frontend creative and quality boundary

The customer homepage already has an original SVG scissors illustration and a reduced-motion animation rule. Remaining grooming-tool motion can use one or two original, non-interactive CSS/SVG tool silhouettes in an editorial banner, with no new runtime library, no licensed GLB, no movement over controls, and an immediate static fallback. Prepare visual approval and reduced-motion/focus/paint-cost review before integration. The existing cream/ivory/orange/charcoal palette, serif headings, modern functional type, salon search and live listings remain the baseline. Dashboard, listing, detail, booking and recovery need browser evidence for mobile, loading/error and keyboard behavior; source inspection alone does not establish visual acceptance.

## Changed files and prepared checks

- `gullygroom_admin/src/features/workspace/FinanceDashboard.jsx`: prepared administrator notification cursor pagination and query isolation.
- `gullygroom_admin/src/test/finance-notification-pagination.test.jsx`: three prepared, **unexecuted** methods for deduplication/cursor, read invalidation and non-admin suppression.
- `gullygroom_frontend/src/features/public/HomeChairStage.jsx`: prepared hook dependency correction; browser and lint verification pending.
- `docs/preverification-source-quality-review.md`: this classification and source evidence.
- `docs/preverification-search-discovery-plan.md`: separate SEO/GEO/AEO and deferred discovery proposals.
- `docs/gullygroom-master-outstanding-work.csv` and `.md`: GG-OUT-060 next action and review evidence; all statuses and blocker flags retained.
- `docs/backend-completion-roadmap.md`: this source-review follow-up and acceptance boundary.

No tests, build, Flyway migration, Docker service, hosted provider call, merge or deployment ran in this review. BE.3-BE.7 remain PARTIAL, BE.8 has not started, Android work is deferred, and all 62 register entries and 33 production blockers remain open at their existing statuses.
