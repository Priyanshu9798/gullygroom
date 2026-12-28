# Phase 10B.2 dashboard implementation and refinement — local evidence

**28 December 2026.** The later Phase 10 dashboard implementation brief explicitly approved the customer, owner, staff and administrator layouts and light theme, and delegated mobile layout choices. This supersedes the preliminary, unapproved priorities recorded in Phase 10B.1. Design approval and local implementation do not establish browser visual or production acceptance.

## Implemented scope

| Role | Local implementation | Connected data and limits |
| --- | --- | --- |
| Customer | Appointment-first account overview, saved-salon preview, booking filters, discovery fallback and responsive workspace navigation. | Existing booking, favourites and discovery routes. The connected booking summary in `Visits.jsx` uses only the fetched results page and labels that limit; the booking list and existing actions remain authoritative. |
| Owner | Today's overview, pending-action priority, chronological appointments and management shortcuts. | Existing owner workspace and booking feed. Connected appointment summary uses the current results page; no projected value or settled revenue metric was invented. |
| Staff | Next active appointment, today's timeline, compact work summary and existing assigned actions. | Existing staff booking feed, membership and service views. Backend membership and booking authorization remain authoritative. |
| Administrator | Critical action centre, approval-page counts, financial REVIEW and failure counts, monitoring state and protected management links. | Existing `/admin/monitoring`, salon-page and finance queries. Approval counts are explicitly limited to the loaded page; monitoring errors and demo mode are never called healthy. Existing MFA and sensitive actions remain on protected screens. |

Customer and administrator workspace layouts use scoped cream/white/peach surfaces, orange actions, visible focus, labelled status, 44 px navigation targets, restrained motion and reduced-motion CSS. At narrow widths summary cards stack and workspace links sit behind a disclosure. The public homepage, booking decisions, payments, refunds, session rules, backend source, database schema and provider configuration were not changed by this dashboard slice. No new dependency was added for the dashboards.

## Mobile navigation and summary refinement

The existing fixed bottom navigation is now role-specific on customer-app workspace routes. Customer uses Home, Bookings, Saved and Profile; owner uses Overview, Bookings and Staff; staff uses Today & schedule and Profile because there is no distinct staff schedule route. A native disclosure exposes the remaining existing workspace destinations, including customer notifications/support and owner management. The admin app hides its generic bottom bar on protected admin pages and uses a compact disclosure for its protected navigation. Desktop sidebar links remain intact. Navigation is keyboard reachable, uses existing routes and active text states, and reserves safe-area space. Browser touch and reflow acceptance is still pending.

The connected owner booking summary explicitly says it represents only the current results page; it does not call a paginated count a whole-day total. A two-page test checks the pending count changes with the fetched page. The customer next appointment is likewise scoped to fetched results. The administrator uses the existing `/admin/monitoring` aggregate counts for financial exceptions and `shopPage.totalElements` for total salons; pending approval count is marked as loaded-page only unless the first page is complete. No aggregate bookings or approvals API was added. An authoritative whole-day owner count and platform-wide approval count remain unavailable in this frontend contract and need a separate backend/product decision if required.

## Verification

Focused customer routing, workspace, operations and connected-booking tests passed after selector updates for the new summary: **72 unique passing customer test methods**, **168 successful executions**, including **96 repeated successful executions**. Focused administrator suites and protected routing passed: **37 unique passing administrator methods**, **47 successful executions**, including **10 repeated successful executions**. Combined dashboard verification evidence is **109 unique passing methods and 215 successful executions**. Intermediate test runs failed on changed headings, duplicated summary/list text and a lazy-route timeout; the affected assertions and timeout were corrected, then the focused suites passed. These counts describe this work session, not the entire repository test inventory.

The subsequent refinement ran only affected tests: customer routing and booking suites had **38 unique passing methods** across **120 successful executions**, with **82 repeated successful executions**; admin routing had **3 unique passing methods** across **3 successful executions**. Four intermediate failures came from test setup/assertions (three route tests expected `Shell` while mounting `AppRoutes` only; one request assertion omitted the existing options argument). Those were corrected and both focused suites passed. Across initial implementation and refinement sessions, the recorded totals are **73 unique passing customer methods / 288 successful executions** and **37 unique passing admin methods / 50 successful executions**. The combined cumulative count is **110 unique methods / 338 successful executions**, of which **228 are repeated successes**. These are execution accounting figures, not an assertion that all repository tests ran in this refinement.

Customer production build passed. Customer lint passed with zero errors and one existing `HomeChairStage.jsx` hook-dependency warning outside this dashboard scope. Administrator build and typecheck passed; scoped ESLint for changed administrator files passed. The administrator repository-wide lint debt recorded in Phase 09C remains outside this slice. No backend tests were rerun because backend source and contracts were unchanged. Build chunks are artifacts, not measured browser transfer or page-load improvement.

Refinement builds passed again. Customer lint had zero errors and the same one homepage hook warning; administrator typecheck and scoped changed-file ESLint passed. No backend source or dependency was changed by the refinement.

## Browser and responsive acceptance

**Pending.** Earlier local Chrome and Edge diagnostics failed before route rendering due to GPU-process/Crashpad problems. This session produced no dashboard screenshots, rendered contrast checks, keyboard or touch journeys, 320/360/390/430/768/1024/1280/1440 px overflow results, or browser performance traces. Source inspection and passing tests do not close these gates. Owner, staff and administrator connected-data previews also require suitable local role fixtures. Current-result-page summaries must be reviewed with multiple pages so users do not mistake them for whole-day totals.

### Manual preview

Use existing local PostgreSQL and Redis only; keep hosted endpoints out of the local environment. Follow the backend startup in [the homepage handoff](phase-10b1-homepage-visual-acceptance.md). In separate terminals from the repository root:

```powershell
cd .\gullygroom_frontend
$env:VITE_DATA_MODE = 'http'
$env:VITE_API_BASE_URL = 'http://localhost:8080/api/v1'
npm run dev
```

```powershell
cd .\gullygroom_admin
$env:VITE_DATA_MODE = 'http'
$env:VITE_API_BASE_URL = 'http://localhost:8080/api/v1'
npm run dev
```

Use the Vite URLs printed by each process and local accounts with CUSTOMER, OWNER, STAFF and ADMIN roles. Review the customer account/bookings and saved routes; owner overview and bookings; staff overview and bookings; administrator overview, approvals, finance, operations and security. At each target viewport capture the visible first screen and scrolled action areas, navigation, long names and amounts, filters, loading/error/empty states, focus order, keyboard and touch operation, and any horizontal overflow. Check protected routes and MFA with local fixtures; never infer permission from a disabled button alone.

## Remaining gates

GG-OUT-052 remains PARTIAL for browser visual and functional acceptance. GG-OUT-039 retains wider Phase 10 homepage and grooming animation review; GG-OUT-048/049 cover browser accessibility and visual approval; GG-OUT-018–020 cover measured browser performance. Chair GLB and editorial imagery rights remain blocked under GG-OUT-051. Phase 09 runtime comparison, Phase 08 security/observability/CI/recovery, hosted financial acceptance and Phase 11 production gates are unchanged. No production readiness is claimed.

The exact [future checkpoint inventory](phase-10b2-checkpoint-preparation.md) separates design documents, homepage and dashboard source, tests, assets, dependencies and excluded unrelated files. No staging or commit occurred.

The subsequent safe-checkpoint request authorizes local commits subject to asset exclusion and reproducibility checks. The homepage now defaults to its original static SVG poster; the optional locally held GLB requires an explicit environment opt-in. This changes no dashboard route, permission or metric semantics. The earlier no-commit statement above describes the preparation review, not the later authorized checkpoint.

The checkpoint-specific fallback change was checked with a production build while the GLB was temporarily absent; the build passed and emitted no GLB. Focused home routing/search passed **13/13**. Those were **13 repeated successful executions and zero newly unique test methods** relative to the 110 unique methods already recorded above, yielding **351 cumulative successful executions, including 241 repeats** across these dashboard/homepage checkpoint sessions. Customer lint still has zero errors and the existing one hook warning. The untracked GLB was restored locally after the build and remains excluded from Git.
