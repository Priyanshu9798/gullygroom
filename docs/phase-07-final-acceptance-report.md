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
- Added an append-only balanced financial journal. Verified captures classify platform cash, fee/commission revenue and (when enabled) salon payable; late captures create a refund liability. Refund completion records a matching journal reversal.

## Verification

- Customer production build: passed; no admin route chunk emitted (463.69 kB raw / 144.05 kB gzip entry JavaScript).
- Customer ESLint: passed after pricing breakdown integration.
- Pricing engine tests: 6 passed. The targeted pricing engine plus legacy Flyway upgrade test passed against PostgreSQL Testcontainers after the migration compatibility fixes.
- Targeted `OperationsTest#signedPayment+lateCapture+capturedCancellationRefund` and all 6 `PricingEngineTest` cases passed against PostgreSQL Testcontainers with migrations through V34, including repeated verification idempotency, balanced capture/refund journals, late-capture handling and cancellation refund completion. The targeted legacy migration upgrade test also passed.
- Admin production build: passed with a Vite warning for a 559.50 kB raw entry chunk.
- Customer full frontend tests: 144 passed across 14 files.
- Admin full frontend tests: 140 passed across 14 files, including 2 new route access tests.
- ESLint passed for both frontends; admin `tsc --noEmit` passed.
- A broad OperationsTest run before the final migration fixes passed 110 tests but had 5 errors (four legacy data constraint cases and one database connection contention failure). Migration handling for legacy rows was adjusted afterward. Targeted pricing/payment tests pass, but the full suite has not been rerun after these changes.
- Full backend, both frontend, Docker, hosted synthetic Razorpay and final post-integration regression suites: not complete.
- Admin browser visual, responsive and axe accessibility checks: not run.

## Security and payment status

- Existing server-side admin role checks and backend APIs are reused by the new app.
- Separate hosting, MFA acceptance, approved identity/access protection, direct-origin bypass protection and deployment CORS/session configuration are not verified.
- Existing Razorpay test-payment support remains in the shared backend. Pricing snapshots, split/full-online quote calculations, capture idempotency and a local financial journal are implemented. Full-online remains gated. Route payouts, settlement processing, reconciliation, dispute workflows and complete configured refund acceptance remain unimplemented and unverified.
- No real-money payment or refund was performed.

## Not implemented

The pricing engine/configuration/snapshot slice is implemented but not accepted pending clean integration and full regression evidence. Razorpay split/full-online collection, webhook hardening and ledger; cancellations/refunds/disputes/settlements; OTP and occupancy lifecycle; referrals/offers/campaign budgets; durable notifications; admin finance/configuration/monitoring; complete customer/owner/staff/admin redesign; browser/axe verification; complete regression, Docker and hosted acceptance all remain outstanding.

## Acceptance decision

- Development GO: **NO-GO**. The pricing slice is not yet fully verified; the complete required Phase 07 modules, regression, browser accessibility/visual acceptance, Docker checks, and approved admin hosting boundary are outstanding.
- Production GO: **NO-GO**. No production deployment or access-control review was performed.
- Owner actions: provide approved admin hosting/access protection and provider credentials or eligibility decisions only when those deployment and payment modules are ready. No owner action is currently needed to finish the independent local implementation work.
