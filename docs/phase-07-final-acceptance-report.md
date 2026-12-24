# Phase 07 final acceptance report

## Release identity

- Branch: `feature/phase-07-payments-settlements`
- Starting baseline: `3581bd7` on `feature/phase-07-payments-settlements`
- Frontend implementation commit: `348da0d`
- Development and Production deployment URLs: none

## Delivered in this worktree

- Separated the existing Super Admin application entry point into `gullygroom_admin/` and removed admin routes and sidebar links from the customer application.
- Preserved the current admin overview, salon approval, user, salon, operations, document review, review moderation and account control workflows in the dedicated app.
- Added GullyGroom orange design tokens, restored visible native scrollbars, corrected payment/demo copy and removed admin-only page/API client paths from the customer frontend.
- Added a TypeScript entry point and typecheck to the dedicated admin app.
- Added V32 for global/salon pricing policies, append-only pricing history and visit price snapshots.
- Added a paise-based pricing calculator for the approved Model A default and optional Model B, walk-in commission waiver, split/full-online quote calculation, admin pricing configuration APIs and quote/booking snapshot wiring.
- Full-online quote acceptance remains disabled by default until marketplace settlement eligibility is verified.
- Added an append-only balanced financial journal. Captures classify platform cash, fee/commission revenue and (when enabled) salon payable; late captures create a refund liability. Verified cancellation refunds reverse the corresponding revenue journal.
- Added versioned global/salon cancellation policies and admin read/update/history endpoints. Refund requests retain policy revision, basis and actor; amounts are capped by captured payments. The default late-cancellation deduction is ₹0 pending an authorized value; no-show refund is limited to the booking's commission snapshot.
- Added append-only cancellation-policy history protection and refund request/status event history, including a baseline snapshot of existing refund states.
- Added PostgreSQL unique occupancy guards so no staff member or chair can have two `IN_PROGRESS` visits concurrently; lifecycle updates map a collision to an HTTP conflict.

## Verification

- Customer production build: passed; no admin route chunk emitted (463.69 kB raw / 144.05 kB gzip entry JavaScript).
- Customer ESLint: passed after pricing breakdown integration.
- Pricing engine tests: 6 passed. The targeted pricing engine plus legacy Flyway upgrade test passed against PostgreSQL Testcontainers after the migration compatibility fixes.
- Targeted `OperationsTest#signedPayment+lateCapture+capturedCancellationRefund` and all 6 `PricingEngineTest` cases passed against PostgreSQL Testcontainers with migrations through V34, including repeated verification idempotency, balanced capture/refund journals, late-capture handling and cancellation refund completion. The targeted legacy migration upgrade test also passed.
- Admin production build: passed without a chunk warning after lazy-loading the sign-in flow; entry JavaScript is 430.97 kB raw / 136.29 kB gzip, with a 127.95 kB auth chunk.
- Customer full frontend tests: 144 passed across 14 files.
- Admin full frontend tests: 140 passed across 14 files, including 2 new route access tests.
- ESLint passed for both frontends; admin `tsc --noEmit` passed.
- A broad OperationsTest run before the final migration fixes passed 110 tests but had 5 errors (four legacy data constraint cases and one database connection contention failure). Migration handling for legacy rows was adjusted afterward. Targeted pricing/payment tests pass, but the full suite has not been rerun after these changes.
- Full backend, both frontend, Docker, hosted synthetic Razorpay and final post-integration regression suites: not complete.
- Headless Chrome mock-mode login visual check passed at 1440×1000 and 390×844. Mobile document/body scroll widths measured 390 px. Chrome accessibility tree exposed the main heading, labeled email/password fields and named buttons. Axe-core is not installed; no full route or axe audit is claimed.
- Targeted cancellation tests passed against PostgreSQL Testcontainers through V36: configured late-cancellation deduction, no-show commission-only refund, salon cancellation full refund, and append-only refund request/completion events.
- PostgreSQL Testcontainers applied V37 and verified both active-service occupancy indexes.

## Security and payment status

- Existing server-side admin role checks and backend APIs are reused by the new app.
- Separate hosting, MFA acceptance, approved identity/access protection, direct-origin bypass protection and deployment CORS/session configuration are not verified.
- Razorpay key ID, secret and webhook secret are absent from the local environment; no test-mode hosted acceptance can run until those are configured. Development hosting URLs/access approvals are also unavailable in this worktree.
- Existing Razorpay test-payment support remains in the shared backend. Pricing snapshots, split/full-online quote calculations, capture idempotency, local financial journal and configurable cancellation/refund rules are implemented. Full-online remains gated. Route payouts, settlement processing, reconciliation, dispute workflows and complete refund acceptance remain unimplemented and unverified.
- No real-money payment or refund was performed.
- No infrastructure telemetry provider or Development deployment is configured, so hosted health/financial monitoring metrics are unavailable rather than zero.

## Not implemented

The pricing engine/configuration/snapshot, local journal, cancellation policy and occupancy guard slices are implemented but not accepted pending complete regression evidence. End-to-end split/full-online collection, webhook hardening, dispute handling and settlement processing; check-in OTP; referrals/offers/campaign budgets; durable notifications; admin finance/configuration/monitoring; complete customer/owner/staff/admin redesign; full route browser/axe verification; complete regression, Docker and hosted acceptance remain outstanding.

## Acceptance decision

- Development GO: **NO-GO**. Pricing/payment slices have targeted evidence, while complete required Phase 07 modules, regression, browser accessibility/visual acceptance, Docker checks, and the approved admin hosting boundary remain outstanding.
- Production GO: **NO-GO**. No production deployment or access-control review was performed.
- Owner actions: provide approved admin hosting/access protection and provider credentials or eligibility decisions only when those deployment and payment modules are ready. No owner action is currently needed to finish the independent local implementation work.
