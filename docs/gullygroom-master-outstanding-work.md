# GullyGroom master outstanding-work register

**Reviewed 28 December 2026.** This register consolidates incomplete acceptance and optional decisions across Phase 07–10 reports and findings. The [CSV](gullygroom-master-outstanding-work.csv) is the field-complete canonical register; IDs and statuses below are generated from the same entries. A phase commit is not closure evidence. Recheck source evidence before closing any entry.

## Status rules

OPEN = not started; PARTIAL = some evidence or implementation; BLOCKED = documented dependency prevents work; DEFERRED = intentionally postponed; CONDITIONAL = only if new evidence justifies it; UNVERIFIED = implementation or configuration exists without acceptance; CLOSED = acceptance recorded; NOT APPLICABLE = documented exclusion. Closure evidence must be added to the CSV before changing an item to CLOSED. No item here is closed by inference.

## Current count

| Status | Entries |
| --- | ---: |
| BLOCKED | 19 |
| CONDITIONAL | 7 |
| DEFERRED | 4 |
| OPEN | 4 |
| PARTIAL | 15 |
| UNVERIFIED | 5 |
| **Total** | **54** |

**Production-blocking entries:** 25. A production-blocking flag records a gate that must be addressed for release; conditional architecture choices are not blockers.

Phase 10C.2–10C.4 adds local discovery/detail source, focused passing tests and a customer build. Chrome and Edge failed before route screenshots, and no connected backend browser acceptance was performed. Thus GG-OUT-039 remains PARTIAL, GG-OUT-048/049 remain OPEN, GG-OUT-051 remains BLOCKED and all 52 existing entries retain their statuses. The [Phase 10C responsive report](phase-10c4-responsive-verification.md) states the exact test executions and browser evidence. The next action is an isolated browser plus disposable local backend review; a Git checkpoint is a separate phase.

## Outstanding items by category

| Category | IDs and current status |
| --- | --- |
| Authentication and session security | GG-OUT-001 UNVERIFIED |
| Tenant isolation and authorization | GG-OUT-002 PARTIAL |
| DTO mass-assignment testing | GG-OUT-003 PARTIAL |
| Administrator MFA and cleanup | GG-OUT-004 DEFERRED |
| Ingress WAF and DDoS | GG-OUT-005 UNVERIFIED |
| Dependency and container security | GG-OUT-006 PARTIAL |
| CI and supply-chain security | GG-OUT-007 PARTIAL |
| Booking concurrency and reliability | GG-OUT-008 PARTIAL |
| Payments refunds settlements | GG-OUT-009 PARTIAL |
| Hosted financial acceptance | GG-OUT-010 DEFERRED |
| Media and private-document security | GG-OUT-011 UNVERIFIED |
| Monitoring and business metrics | GG-OUT-012 PARTIAL |
| Redis telemetry and alerts | GG-OUT-013 PARTIAL |
| Alert delivery | GG-OUT-014 DEFERRED |
| Backup automation and retention | GG-OUT-015 PARTIAL |
| Disaster recovery | GG-OUT-016 PARTIAL |
| Financial and storage reconciliation | GG-OUT-017 DEFERRED |
| Browser performance | GG-OUT-018 BLOCKED; GG-OUT-019 BLOCKED |
| Frontend request and image performance | GG-OUT-020 BLOCKED |
| Frontend quality debt | GG-OUT-021 OPEN |
| JVM and native memory | GG-OUT-022 BLOCKED; GG-OUT-023 BLOCKED |
| Garbage collection and startup | GG-OUT-024 BLOCKED; GG-OUT-025 BLOCKED |
| Hikari and database budgets | GG-OUT-026 BLOCKED; GG-OUT-027 BLOCKED; GG-OUT-028 BLOCKED |
| Redis resource usage | GG-OUT-029 BLOCKED; GG-OUT-030 BLOCKED |
| Scheduled-job resource use | GG-OUT-031 BLOCKED; GG-OUT-032 BLOCKED |
| Backend concurrency | GG-OUT-033 BLOCKED; GG-OUT-034 BLOCKED |
| Docker runtime | GG-OUT-035 BLOCKED |
| Comparative backend performance | GG-OUT-036 BLOCKED |
| Hosted performance | GG-OUT-037 UNVERIFIED; GG-OUT-038 UNVERIFIED |
| Phase 10 frontend redesign | GG-OUT-039 PARTIAL |
| Frontend accessibility | GG-OUT-048 OPEN |
| Frontend visual acceptance | GG-OUT-049 OPEN |
| Optional 3D chair assessment | GG-OUT-050 PARTIAL |
| Frontend asset rights | GG-OUT-051 BLOCKED |
| Dashboard design and local implementation | GG-OUT-052 PARTIAL |
| Phase 11 production acceptance | GG-OUT-040 OPEN |
| Deferred architecture | GG-OUT-041 CONDITIONAL; GG-OUT-042 CONDITIONAL; GG-OUT-043 CONDITIONAL; GG-OUT-044 CONDITIONAL; GG-OUT-045 CONDITIONAL; GG-OUT-046 CONDITIONAL; GG-OUT-047 CONDITIONAL |

## Highest-priority release gates

Hosted financial test-mode acceptance and administrator cleanup; ingress/WAF/DDoS; risk-based remaining authorization and DTO coverage; container/CI supply-chain checks; hosted private storage controls; business/Redis metrics and alert delivery; automated encrypted backups and a timed restore with mandatory session invalidation, signing-key rotation, privileged-access review and financial/storage reconciliation. See each P1 CSV entry for evidence and acceptance method. Existing local fixes remain accepted; the register does not reopen them.

## Blocked measurement dependencies

Browser items GG-OUT-018–020 require a working isolated browser; Chrome and Edge failed before a minimal page rendered, with GPU root cause unconfirmed. Actual JavaScript transfer, API and image request counts, responsive image selection, LCP, CLS and main-thread work remain unmeasured. Backend runtime items GG-OUT-022–036 require adequate memory and Docker access; available memory was about 0.63–0.75 GB, one swap sample about 1.88 GB, and Docker access was denied. No app or disposable services were started. GG-OUT-037–038 require authorized hosted inventory. Phase 09F can be planned, but no comparative backend acceptance follows without same-condition runtime samples.

## Deferred architecture decisions

GG-OUT-041–047 remain CONDITIONAL. GG-OUT-050 began as a conditional chair choice; the later approved Phase 10B direction authorized a local lazy GLB pilot, so its current status is PARTIAL. Further 3D expansion remains optional and evidence-dependent. Option A retains React Query and optimized PostgreSQL; Redis remains for security and SMS spending. Public Redis caching, Caffeine, a new Redis instance, media variant pipeline, alternative storage, booking-service extraction and paid infrastructure need new evidence and separate approval. GLB and editorial-image redistribution rights are a separate mandatory release gate under GG-OUT-051.

## Recovery policy and future maintenance

The approved policy targets encrypted backups every six hours and 14-day retention, with proposed six-hour database RPO and four-hour RTO after prerequisites. Hosted automation and these targets are unverified. A rollback must invalidate sessions, rotate signing keys, review privileged access and reconcile financial and storage state before unsafe workers resume.

Every subsequent phase must read this register; identify affected IDs; update evidence, status and acceptance criteria; add newly discovered gaps; preserve stable IDs and blocked items; record closure evidence; keep conditional architecture separate; and report remaining production blockers. Do not delete an entry without documented resolution or explicit owner approval.

## Phase 09F.1 preparation update

The [benchmark plan](phase-09f1-benchmark-plan.md), [workload catalogue](phase-09f1-workload-catalogue.md), [result schema](phase-09f1-benchmark-result-schema.csv) and [unexecuted runbook](phase-09f1-execution-runbook.md) define future measurement for GG-OUT-022–036. Their CSV evidence and next actions now note preparation only. All 15 entries remain **BLOCKED** pending adequate host memory and Docker access; no runtime measurement or closure evidence was added. GG-OUT-018–020 browser blockers and GG-OUT-037–038 hosted gaps are unchanged. Totals remain 47 entries and 22 production blockers.

## Phase 10A audit update

The [architecture audit](phase-10a-frontend-architecture-audit.md), [route inventory](phase-10a-route-feature-inventory.csv) and [design proposal](phase-10a-design-system.md) are source-level planning evidence for GG-OUT-039. Implementation remains OPEN. New stable IDs GG-OUT-048 and GG-OUT-049 track WCAG 2.2 AA journey verification and approved visual/mobile acceptance; both are OPEN and production blocking. Browser performance GG-OUT-018–020 remains BLOCKED, including LCP, CLS, transfer and image selection. The current register has **49 entries, 18 BLOCKED and 24 production blockers**. No backend item closed and no optional architecture decision was promoted to mandatory work.

## Phase 10A.1 feasibility update

The [chair assessment](phase-10a-3d-webgl-feasibility.md) is source-level planning evidence. GG-OUT-050 tracks optional 3D selection as CONDITIONAL and nonblocking; it adds no runtime acceptance claim. The register now has **50 entries, 18 BLOCKED and 24 production blockers**. GG-OUT-018–020, GG-OUT-039 and GG-OUT-048/049 remain unchanged. A static functional hero is the default while any 3D enhancement awaits licensed assets, browser measurements and separate approval.

## Phase 10B integration update

The later approved creative direction superseded the earlier static-only planning preference. The [local homepage report](phase-10b-premium-homepage-integration.md) records a lazy GLB enhancement with static poster fallback, retained real customer API and routing behavior, a passing build and lint, and 145 unique passing customer test methods across the full-suite and focused routing evidence. Chrome failed before rendering, so GG-OUT-039 and GG-OUT-050 are PARTIAL. GG-OUT-048/049 and browser performance GG-OUT-018–020 remain open or blocked. [Asset rights](phase-10b-assets.md) are a new release gate GG-OUT-051; [role dashboard proposals](phase-10b-dashboard-design-proposals.md) require approval under GG-OUT-052. The current register contains **52 entries, 19 BLOCKED and 25 production blockers**. No earlier security, financial, recovery or hosted gate was closed.

## Phase 10B.1 acceptance preparation update

The [homepage acceptance handoff](phase-10b1-homepage-visual-acceptance.md) supplies exact local startup commands and desktop/mobile review criteria. Source evidence does not establish rendered visual, accessibility or performance acceptance. GG-OUT-049 now explicitly tracks desktop and mobile homepage visual approval; GG-OUT-048 tracks browser accessibility journeys; GG-OUT-019/020 track actual browser performance and requests. GG-OUT-051 tracks chair GLB and editorial-image rights. The [isolated dashboard wireframes](phase-10b1-dashboard-wireframes.md) require four separate approvals under GG-OUT-052 and change no workspace source. All statuses and earlier production gates remain: **52 entries, 19 BLOCKED and 25 production blockers**.

## Phase 10B.1 preliminary dashboard feedback

The user identified preliminary priorities for each role: customer upcoming appointment with a useful salon discovery fallback; owner today's business overview together with urgent pending actions; staff next appointment followed by today's chronological schedule; administrator critical exceptions together with platform health and operational overview. These are not final layout approvals. GG-OUT-052 remains DEFERRED for four separate visual approvals, and no dashboard or later frontend phase may start yet. GG-OUT-039 explicitly retains missing broader grooming-tool animation review; GG-OUT-049 mobile and desktop visual acceptance, GG-OUT-048 browser accessibility, GG-OUT-019/020 browser performance, and GG-OUT-051 asset licensing remain incomplete. All earlier production gates and counts remain unchanged.

## Phase 10 dashboard implementation update

The later [approved implementation brief](phase-10b2-dashboard-implementation.md) expressly approves all four dashboard layouts and the light theme, superseding the preliminary feedback status above. Local customer, owner, staff and administrator dashboard work now reuses existing role routes and booking/monitoring APIs. Focused tests and builds pass, but browser rendering, 320–1440 px responsive screenshots, keyboard journeys, touch checks and live role data acceptance remain pending. GG-OUT-052 is PARTIAL; GG-OUT-048/049 and browser performance GG-OUT-018–020 remain open or blocked. The register still has **52 entries, 19 BLOCKED and 25 production blockers**. Missing grooming animation review, chair/photo licensing, backend runtime, financial, security, CI and hosted gates remain unresolved.

## Phase 10B.2 navigation and summary refinement

The customer app's existing bottom navigation now uses supported primary destinations per role; each workspace exposes secondary links through a disclosure. The admin app uses a compact protected navigation disclosure on mobile. Owner/customer booking summaries remain scoped to the fetched page. Administrator financial exception counts come from the existing aggregate monitoring endpoint, while approval counts remain page-scoped unless the first page is complete. A two-page booking regression passed. GG-OUT-052 stays PARTIAL until rendered mobile/desktop, touch, keyboard and protected-role review. The 52 entries, 19 BLOCKED statuses and 25 production blockers remain unchanged; GG-OUT-050 remains PARTIAL and asset rights GG-OUT-051 remains BLOCKED.

## Safe local checkpoint asset boundary

The reproducible homepage now defaults to the original static SVG chair. The untracked user-supplied GLB is loaded only with an explicit local environment opt-in; a production build with that file absent passed and emitted no GLB. Search and salon discovery passed focused routing checks. GG-OUT-050 remains PARTIAL for the optional local 3D pilot; GG-OUT-051 remains BLOCKED until chair and editorial-image rights are established. A Git checkpoint changes no visual, accessibility, performance, security or production acceptance status. All 52 entries and 25 production blockers remain.

## Phase 10C.1 design and colour correction update

The [feature inventory](phase-10c1-discovery-feature-inventory.csv), [discovery proposal](phase-10c1-discovery-design-proposal.md), [detail proposal](phase-10c1-salon-detail-design-proposal.md), [four wireframes](phase-10c1-responsive-wireframes.md) and [implementation plan](phase-10c1-implementation-plan.md) are source-level design preparation. The user approved compact cards, inline expandable filters, editorial detail, original category artwork and a proposed sticky mobile booking CTA; the complete discovery and detail layouts still need separate approval. The [global palette correction](phase-10c1-colour-correction.md) updates customer and administrator CSS. Local Chrome rendered customer desktop and emulated mobile homepage screenshots on the production preview; the backend was unavailable, and computed colours, dashboard surfaces, full desktop/mobile visual approval and WCAG journeys remain unverified. HTTP listing does not provide prices or service categories, and its search matches salon name only. GG-OUT-039 remains PARTIAL; GG-OUT-048/049 remain OPEN; GG-OUT-018–020 remain BLOCKED; GG-OUT-050 remains PARTIAL; GG-OUT-051 remains BLOCKED; GG-OUT-052 remains PARTIAL. All 52 IDs, 19 BLOCKED statuses and 25 production blockers remain. No booking, financial, backend or hosted gate has closed.

Phase 10D.1 added GG-OUT-053 and GG-OUT-054 as PARTIAL design/acceptance items. None of the previous 52 statuses changed; the production-blocking count remains 25. Booking layouts awaited approval at that point; the later Phase 10D.2 approval superseded this gate. Existing GG-OUT-008/009/010/048 retain the reliability, financial and accessibility release gates.

Phase 10D.2�10D.6 implemented the approved local HTTP booking wizard and status presentation. GG-OUT-053 and GG-OUT-054 remain PARTIAL because connected booking/payment, rendered eight-width, accessibility and hosted financial acceptance are absent. The register remains 54 unresolved items and 25 production blockers. Source and synthetic tests do not close GG-OUT-008/009/010/048 or prior security, CI, recovery, asset and hosted gates. See the [Phase 10D responsive evidence](phase-10d6-responsive-verification.md) and [findings](phase-10d-findings.csv).


The missing customer-facing cancellation-policy text in finding GG-10D-04 is tracked under GG-OUT-053's connected booking experience and GG-OUT-054's payment/status presentation. The booking options response does not supply policy text. Acceptance needs approved policy content or a separately approved API contract change; this checkpoint supplies neither. Browser refresh and direct URL/Back recovery remain under GG-OUT-053; connected payment, verification, webhook and refund acceptance remain under GG-OUT-054 and the existing financial gates.
