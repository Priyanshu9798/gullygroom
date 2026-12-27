# Phase 07 final acceptance report

## Latest local verification checkpoint — 27 December 2026

Phase 07A targeted investigation: **PASS**; its confirmed MFA replacement gap is implemented. Phase 07B local verification: **PASS** under memory-aware non-forked execution — complete replacement integration class 17/17, affected MFA security suite 6/6, and previously verified dedicated frontend suite 4/4. Actual PostgreSQL rollback, Redis rate limiting, persisted failed-attempt audit events, concurrent confirmation, privileged access/refresh-token rejection and notification delivery/failure behavior were exercised. Phase 07 financial local verification: **PASS for implemented scope** — prior targeted payment set 10/10 plus three new PostgreSQL methods 3/3 for settlement safeguards, concurrent verification and journal rollback. Full-online payment remains default-off outside its isolated test. Normal forked/CI execution is unverified. Full hosted Razorpay Test Mode acceptance and synthetic administrator cleanup are **DEFERRED**; production readiness is **BLOCKED**. See `phase-07-local-closure-report.md` for exact evidence and limits.

## Release identity

- Branch: `feature/phase-07-payments-settlements`
- Starting baseline for this continuation: `b82d315`; latest independent-work baseline: `ea5d395`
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
- Added V38 append-only correcting journals that defer captured customer fees and commissions until service completion. New capture postings are deferred; service completion, no-show fee recognition, cancellation retention and refund reversals use the immutable booking snapshots.
- Added V39 provider event ID deduplication, dispute records and append-only dispute event history, default-off settlement policy, idempotent settlement records and reconciliation eligibility for completed full-online visits with no pending refund or active dispute. Route transfers are not executed.
- Added admin finance and monitoring APIs for settlement/dispute queues, reconciliation, payment/refund/settlement failures, PostgreSQL database size, dependency health and Stratus configuration. Monitoring now reports Stratus object and pending-deletion counts from application metadata. Storage bytes remain unavailable because the adapter exposes no usage metric and historical object sizes were not recorded; the API explicitly labels the byte source unavailable.
- Added V40 short-lived HMAC check-in OTP challenges delivered to the customer's verified phone. Staff check-in requires one-time verification; resend cooldown and bounded attempts are enforced. Test profile alone can return the OTP to tests.
- Added V41 customer first-booking fee and salon first-20-booking commission waivers, bounded by a 30-day salon introduction window. Waivers are saved into locked price snapshots. V42 permits zero-advance bookings to confirm directly without creating a zero-value Razorpay order.
- Added a dedicated admin finance dashboard backed by live APIs, with responsive tables, loading/error states and explicit unavailable storage reporting. It is a lazy-loaded route chunk.
- Added V43 customer referral codes and first completed booking attribution. Referral eligibility waits for a configured dispute window and no active disputes; reward amount and dispute window remain unset until configured by an authorized admin.
- Added V44 non-withdrawable customer fee and commission waiver campaigns, budget reservation accounting under a locked campaign row, unique active redemption constraints, retry after a released reservation, and customer booking code entry.
- Added admin-only offer campaign and customer referral policy APIs and a live-data admin configuration dashboard.
- Added V45 salon referral codes and completed captured booking counting; reward eligibility begins after 10 genuine qualifying bookings and its amount remains unset until admin configuration. Owner referral page reads the live API.
- Connected the customer notification page to the durable booking inbox API with mark-read actions. Existing customized booking emails are delivered through the retryable inbox worker.
- Split captures journal only money collected by the platform. Salon service balance paid directly at the salon is not posted as platform cash or salon payable. Full-online captures retain salon payable, and Route payout execution remains disabled.
- Added V46 audited admin dispute triage with operator notes. Only signed provider events can record won, lost, or closed outcomes.
- Added V47 salon-funded percentage, fixed, combo, first-visit, day-specific and off-peak offers. Owner drafts require admin approval; quote and booking snapshots retain the offer and savings. The discount reduces the salon-funded service portion and payable, while platform fee and commission accounting remain separate. Offer use is reserved during the booking transaction and consumed or released with its lifecycle.
- Added V48 verified Route linked-account records and V49 one-time provider dispute action claims. Admin APIs expose transfer preview, reconciliation, linked-account verification and provider dispute contest/accept. Provider mutations are disabled by default. Transfer execution checks service completion, captured payment, refund/dispute holds, verified account and settlement eligibility; ambiguous transfers require reconciliation rather than blind retry. Confirmed settlements create an idempotent, balanced payable-to-cash journal.
- Connected customer offer selection, owner offer submission, admin offer review, provider action previews and dispute actions to backend APIs. Financial dashboards use backend values.

## Verification

- Customer production build: passed; no admin route chunk emitted (463.69 kB raw / 144.05 kB gzip entry JavaScript).
- Customer ESLint: passed after pricing breakdown integration.
- Pricing engine tests: 6 passed. The targeted pricing engine plus legacy Flyway upgrade test passed against PostgreSQL Testcontainers after the migration compatibility fixes.
- Targeted `OperationsTest#signedPayment+lateCapture+capturedCancellationRefund` and all 6 `PricingEngineTest` cases passed against PostgreSQL Testcontainers with migrations through V34, including repeated verification idempotency, balanced capture/refund journals, late-capture handling and cancellation refund completion. The targeted legacy migration upgrade test also passed.
- Admin production build: passed without a chunk warning after lazy-loading the sign-in flow; entry JavaScript is 430.97 kB raw / 136.29 kB gzip, with a 127.95 kB auth chunk.
- Customer full frontend tests: 144 passed across 14 files.
- Admin full frontend tests: 140 passed across 14 files, including 2 new route access tests.
- ESLint passed for both frontends; admin `tsc --noEmit` passed.
- An earlier OperationsTest run exposed four legacy data constraint cases and one database connection contention case. Migration handling and test pool capacity were adjusted; the final backend regression below passed after those changes.
- Final backend regression: 217 tests, 0 failures, 0 errors, 1 skipped across 21 Surefire reports; OperationsTest 125/125 and PostgreSQL integration 9/9. Browser is opt-in and ran separately.
- Final customer Vitest: 144/144; final admin Vitest: 141/141 with one worker. Both lint checks, admin TypeScript typecheck and production builds passed.
- Seeded Edge browser test: 1/1 passed. It exercised customer booking and notifications at 1366 and 390 px, owner at 1366 px, staff at 390 px, and the dedicated admin review/moderation flow at desktop and mobile sizes. Screenshots are local in `gullygroom_backend/target/phase07-browser/`. Accessible label and named-button queries passed; no axe audit is claimed.
- Docker Compose configuration and local backend image build (`gullygroom-phase07:local-acceptance`) passed. Hosted Razorpay acceptance remains unavailable.
- Subsequent Stratus monitoring change: focused `AdminInfrastructureControllerTest` passed 1/1, backend compilation passed, and admin lint/build passed. The current integrated release cycle below includes this change.
- Headless Chrome mock-mode login visual check passed at 1440×1000 and 390×844. Mobile document/body scroll widths measured 390 px. Chrome accessibility tree exposed the main heading, labeled email/password fields and named buttons. A later axe-core route audit is recorded below.
- Targeted cancellation tests passed against PostgreSQL Testcontainers through V36: configured late-cancellation deduction, no-show commission-only refund, salon cancellation full refund, and append-only refund request/completion events.
- PostgreSQL Testcontainers applied V37 and verified both active-service occupancy indexes.
- Focused PostgreSQL Testcontainers checks passed for deferred revenue recognition at completion, dispute webhook event deduplication, OTP check-in attempt counting and one-time use, and first-booking/salon introductory waivers including zero-advance confirmation. Flyway applied through V42 in the passing promotion test.
- Latest focused PostgreSQL Testcontainers run passed 4/4 for campaign budget reservation/release/retry, customer referral safeguards, salon referral attribution, and legacy migration upgrade count; Flyway applied through V45. Backend compilation also passed after the referral and offer integration.
- Latest admin build emits a 431.61 kB raw / 136.49 kB gzip entry, a 9.55 kB finance route, and a 6.27 kB campaign route. Customer entry is 464.39 kB raw / 144.21 kB gzip. The old 559.50 kB admin warning is resolved by route splitting.
- Current integrated backend release run: 228 tests, 0 failures, 0 errors, 2 skipped across 24 Surefire reports, including migrations through V49. The photo rejection case was adjusted to retry only the existing decoder-busy interval after an asynchronous child shutdown; its targeted rerun passed. Provider action contract/service tests and salon offer eligibility, quote, snapshot and budget checks passed. This current result supersedes earlier test counts above.
- Current customer and admin lint and production builds passed. Customer entry is 464.50 kB raw / 144.22 kB gzip; admin entry is 431.61 kB raw / 136.49 kB gzip with finance and campaign route chunks. Docker Compose configuration and local backend image build passed after V49.
- Final isolated frontend regression passed: customer Vitest 144/144 across 14 files; admin Vitest 141/141 across 14 files. The booking test mock now accounts for the new salon-offer lookup. An admin route timing failure under simultaneous builds/tests passed on targeted rerun and in the isolated full suite.
- The final authenticated browser rerun after the UI changes passed: customer 12, owner 36, staff 6 and admin 14 route/viewport views (68 total), with zero reported overflow, unnamed buttons, unlabeled fields, missing image alternatives, page errors or axe WCAG 2 A/AA and 2.1 AA violations. It checks rendered states only; manual keyboard and screen-reader review remain.

## Security and payment status

- Existing server-side admin role checks and backend APIs are reused by the new app.
- Phase 06.2 identifies the approved Development Catalyst project `75931000000070001`, AppSail service `gullygroom-backend` and Slate site `gullygroom-frontend`. Phase 07 needs a separate admin Slate application and approved access protection; its name, MFA enforcement, direct-origin bypass protection and deployment CORS/session configuration are not verified. The existing Development targets need environment and access checks before a new deployment, not a fresh selection request.
- The separate admin hosting boundary and release checks are prepared in [phase-07-development-admin-hosting.md](phase-07-development-admin-hosting.md). No new admin Slate target or MFA gate was provisioned.
- Razorpay key ID, secret and webhook secret are absent from the local environment; no test-mode hosted acceptance can run until those are configured. Development hosting URLs/access details are also unavailable in this worktree.
- Existing Razorpay test-payment support remains in the shared backend. Pricing snapshots, deferred platform revenue, split/full-online quote calculations, capture idempotency, signed webhook validation, provider event deduplication, dispute ingestion and settlement eligibility/reconciliation records are implemented locally. Provider action contracts and guarded Route transfer code are implemented and tested with mocks; actual Route execution remains disabled pending provider eligibility and authorized live acceptance.
- No real-money payment or refund was performed.
- No infrastructure telemetry provider or Development deployment is configured, so hosted health/financial monitoring metrics are unavailable rather than zero.

## Not implemented

Referral reward policies have no approved amounts. Provider mutations, hosted acceptance, access-protected admin hosting and provider live verification remain outstanding. No real Route payout is authorized.

## Acceptance decision

- Development GO: **NO-GO** for deployment. Existing Development AppSail and customer Slate targets are documented, but protected Razorpay test credentials, the separate admin hosting/access boundary and hosted synthetic acceptance are incomplete. Real payout execution remains disabled.
- Production GO: **NO-GO**. No production deployment or access-control review was performed.
- Owner actions after local acceptance: provide protected Razorpay test credentials and approve the separate Development admin Slate identity/access and MFA boundary. Existing Development AppSail and customer Slate targets are already recorded in Phase 06.2. Referral reward values remain unset pending an approved amount; Route payout activation remains blocked on Razorpay eligibility and live acceptance. No owner action is currently needed to continue independent local implementation.

## Development deployment readiness check — 25 December 2026

This read-only continuation checked the approved Catalyst Development project `75931000000070001`. No Phase 07 deployment or hosted synthetic transaction was performed. The existing backend URL is `https://gullygroom-backend-50048924081.development.catalystappsail.in`; the existing customer Slate URL is `https://gullygroom-frontend-ambthhjm.onslate.in`. No separate admin hosting URL exists in the available configuration. One bounded probe returned backend readiness 503, backend liveness 503 and customer Slate 200. The intermittent 503 origin remains unattributed.

The connected Neon project `lively-surf-17058201`, Development branch `phase05-staging`, has successful Flyway history through V31. Phase 07 V32–V49 are pending there. There is no configured snapshot schedule and no current pre-V32 backup/recovery verification; the newest named backup branch is `backup-before-v28-20261222`. The project history retention is six hours. This does not satisfy the migration recovery gate. The previous local Testcontainers migration checks remain passing evidence, but do not substitute for a current hosted backup and restore check.

The connected Cloudflare account and zone are readable, but Access API calls report `access.api.error.not_enabled`. No admin Access application, operator MFA policy, origin restriction or direct-origin bypass test could be configured or verified. The supplied account zone has no admin DNS hostname. The six named provider/Cloudflare variables are absent from commands launched by this workspace. Raw values were pasted into chat; they must be rotated and placed in an approved secret store before provider authentication or deployment. No credential values are recorded here.

Local artifact identities from source revision `d3a633e`: backend JAR SHA-256 `45397bc8426aede8b568d438c82338b0d19c777c14f2288bf6c6b46ce1e6fe83` (contains V47 and V49); customer `dist/index.html` SHA-256 `7db4cfd10ca9dd210f0259da3a8132f3f5bdf85ed1d52b26d5b0d93d25529b0b`; admin `dist/index.html` SHA-256 `2565a5a6e972765b4084d50f4801aada0772bfbaf2c71880830c1c6fd758dc58`. No Zoho deployment ID or hosted build identity is available. Docker Desktop was not running during this continuation, so a fresh Zoho image/archive was not prepared. The prior local regression and browser evidence was reused without rerunning it.

- Development GO: **NO-GO**. Blockers: Access service enablement on an approved free plan, approved admin hostname and operator MFA policy, direct-origin bypass protection, rotated credentials accessible through a secret store, a current recoverable Development backup, and resolution or operational diagnosis of the backend 503. After those gates, deploy to the existing Development AppSail/customer Slate targets plus a separately protected admin target and run Razorpay Test Mode synthetic acceptance.
- Production GO: **NO-GO**. No production deployment, real payment or payout is authorized. `RAZORPAY_ROUTE_EXECUTION_ENABLED=false` and `DOCUMENT_STORAGE_ENABLED=false` remain required for any Development release.

## Development recovery checkpoint — 25 December 2026

The connected Neon organization is on the Free plan. Before this checkpoint, project `lively-surf-17058201` had nine branches and the Development branch `phase05-staging` had 31 successful Flyway migrations, through V31. A no-compute child branch `backup-before-phase07-20261225` (`br-floral-block-awi6z6ff`) was created from Development at parent LSN `0/37265A0`, timestamp `2026-12-25T03:59:15Z`. Neon subsequently reported the branch `ready`, with the expected Development parent and zero compute usage. This verifies the recovery-point metadata, not an exercised restore or SQL-level copy. The project now uses all ten Free-plan branch slots; no existing branch was deleted and production was untouched.

No `AGENTS.md` was found in the workspace or its parent directories. The six named Razorpay/Cloudflare variables remain absent from this workspace process, so Test Mode authentication cannot be verified without using the previously exposed credentials. Cloudflare Access still reports activation required. Manual Access activation, an approved admin hostname, and an authorized email/MFA policy are outstanding; no admin application or DNS change was made. Deployment and hosted acceptance remain blocked. Prior local passing suites were not rerun.


## Application-Level Administrator MFA & Security Continuation — 25 December 2026

Cloudflare Zero Trust is no longer a mandatory deployment dependency. Application-level administrator security has been implemented using Spring Boot, PostgreSQL, Redis, and React:

- **Database (`V50__admin_mfa_security.sql`)**: Added `admin_mfa_credentials` (AES-256-GCM encrypted TOTP secrets, `enabled`, `last_used_step` for replay protection), `admin_mfa_recovery_codes` (BCrypt-hashed, single-use recovery codes), `admin_allowlist` (email allowlisting), and `refresh_sessions.mfa_verified` / `mfa_verified_at`.
- **Backend (`com.gullygroom.auth.mfa.*`, `JwtTokenService`, `JwtUserStatusConverter`, `RefreshSessionService`)**:
  - Mandatory RFC 6238 TOTP MFA (`TotpService`) compatible with Google Authenticator and standard authenticator apps.
  - Password-only `ADMIN` logins receive `ROLE_ADMIN_MFA_PENDING` and cannot access `/api/v1/admin/**` (including direct-origin requests) until TOTP or recovery code verification completes.
  - Short-lived admin sessions (access JWT capped at 900s, refresh session capped at 14400s), `RedisRateLimiter` on MFA attempts, TOTP replay protection (`last_used_step`), single-use recovery codes, and step-up fresh MFA reauthentication (`POST /api/v1/admin/mfa/reauth`, 300s window).
  - **Security Limitation**: Application-level MFA does not provide the same network-level isolation as Cloudflare Zero Trust.
- **Admin Frontend (`gullygroom_admin/src/features/auth/AdminMfaGate.jsx`)**: Added MFA enrollment with QR code (`qrcode`), manual setup key copy, TOTP verification, single-use recovery code handling, and `AdminReauthDialog` for sensitive operations.
- **Verification**:
  - `AdminMfaSecurityTest`: 3/3 passed (AES-256-GCM round-trip, `otpauth://` URI, TOTP invalid/replay rejection).
  - `gullygroom_admin`: 141/141 Vitest tests passed, `tsc --noEmit` passed, `vite build` passed.
  - `gullygroom_frontend`: `vite build` passed.
- **Remaining Hosted Gates**:
  - Apply Neon Development migrations `V32`–`V50` (recovery branch `backup-before-phase07-20261225` is already in place).
  - Deploy backend to Catalyst AppSail and frontends to Catalyst Slate / separate admin hosting using `%LOCALAPPDATA%\GullyGroom\phase07-secrets.clixml`.
  - Execute hosted Razorpay Test Mode synthetic acceptance.
  - Development GO: **NO-GO** (pending hosted migration, deployment, and Razorpay Test Mode acceptance). Production GO: **NO-GO**.


## V50 Migration Fix & PostgreSQL Verification — 25 December 2026

- **Observed Hosted Failure**: Neon Development migration reached `V50__admin_mfa_security.sql` after applying `V32`–`V49`, and failed with SQL State `42P01` (`ERROR: relation "user_accounts" does not exist`). Flyway rolled back V50 cleanly.
- **Root Cause**: `UserAccount` (`V2__auth_and_users.sql`) maps to table `users`, not `user_accounts`.
- **Correction**: Updated `V50__admin_mfa_security.sql` foreign keys (`admin_mfa_credentials.user_id`, `admin_mfa_recovery_codes.user_id`, `admin_allowlist.added_by_user_id`) to reference `users(id)`.
- **Script Hardening**: Updated `scripts/run-neon-dev-migrations.ps1` to use process-scoped `FLYWAY_URL`, `FLYWAY_USER`, `FLYWAY_PASSWORD` environment variables (never command-line credentials), added `-PreflightOnly`, `flyway:validate`, Development URL safety check, and `-Dflyway.target=50`.
- **PostgreSQL Verification**: `FlywayV50MigrationTest` (Testcontainers PostgreSQL 16) verified `V1`–`V49` followed by `V49 -> V50` upgrade and presence of all V50 tables and `refresh_sessions` columns.

## Final Local Regression & V50 PostgreSQL Verification — 25 December 2026
- `FlywayV50MigrationTest`: **1/1 passed** (PostgreSQL 17.12 Testcontainers: `V1`–`V49` + `V49 -> V50` upgrade).
- `AdminMfaSecurityTest`: **6/6 passed**.
- Complete backend regression (`mvn clean test`): **235 run, 0 failures, 0 errors, 2 skipped** (opt-in browser tests).
- `gullygroom_admin`: **141/141** Vitest tests passed, `tsc --noEmit` passed, `vite build` passed.
- `gullygroom_frontend`: `vite build` passed.
- Remaining hosted gates: Neon Development `V50` migration, Catalyst Development deployment, and Razorpay Test Mode synthetic acceptance.

### Hosted Razorpay Test Mode Acceptance Status
- **Verified in script (`scripts/run-razorpay-test-acceptance.ps1`)**: `rzp_test_*` key prefix check, backend readiness (`200`), invalid webhook signature rejection (`4xx`).
- **Pending hosted execution (after Catalyst Development deployment)**: Full and split payment flows, payment signature verification, duplicate webhook idempotency, full/partial refunds, balanced ledger reconciliation, and settlement/dispute safeguards.

### Phase 07 continuation — 26 December 2026

- **Local payment regression: PASS** — targeted `OperationsTest` payment set passed 10/10, covering signed payment verification, split/full pricing, invalid and duplicate webhooks, duplicate capture handling, refunds and retry isolation, balanced journals, and dispute ingestion/deduplication/triage.
- **Hosted Development gates: BLOCKED** — exact Neon Development identity/recovery state could not be re-verified because Neon connection credentials were absent from the approved local vault. Catalyst CLI target authentication could not be verified, and the separate approved admin Slate target/access boundary remains unavailable. No hosted database mutation, deployment, real payment, payout, or Razorpay acceptance was performed.
- **Security posture:** live credentials, real payments, Route transfers, payouts, and production changes remain disabled.

### Hosted Development continuation — 26 December 2026

- **Neon identity/migrations: PASS** — project `lively-surf-17058201`, Development branch `phase05-staging` (`br-fancy-fire-aw8htf3l`), PostgreSQL 18; `flyway_schema_history` reports V50 success with checksum `-168352972`. Recovery branch `backup-before-phase07-20261225` (`br-floral-block-awi6z6ff`) is ready/no-compute with parent LSN `0/37265A0`.
- **Catalyst target authentication: PASS** — authenticated CLI user matched the approved Catalyst project `75931000000070001`, Development environment.
- **Customer Slate: PASS** — deployed and live at `https://gullygroom-frontend-ambthhjm.onslate.in` (HTTPS/HTTP 200).
- **Admin Slate: PASS** — deployed and live at `https://gullygroom-admin-dzbtlozh.onslate.in` (HTTPS/HTTP 200).
- **Backend AppSail: BLOCKED** — liveness and readiness both returned HTTP 503. No backend deployment, CORS authorization, administrator MFA verification, or Razorpay hosted acceptance was performed after this failed gate.
- **Development acceptance: NO-GO** — backend availability is a required prerequisite. Production remained untouched; live payments and payouts remained disabled.
- **Backend wake-up recheck: PASS/FAIL split** — liveness, readiness, and `/api/v1/status` returned HTTP 200. CORS verification **FAIL**: both approved Slate origins returned HTTP 403 without an `Access-Control-Allow-Origin` header. Direct unauthenticated admin access remained correctly rejected with HTTP 401; CSRF bootstrap returned HTTP 200. Razorpay Test Mode hosted acceptance and final commit preparation remain BLOCKED until the approved Development origins are accepted by backend CORS.

### Custom-domain security and Razorpay recheck — 26 December 2026

- **CORS/API proxy: PASS** — `https://gullygroom.anonymouschat.online` and `https://admin-gullygroom.anonymouschat.online` returned origin-specific `Access-Control-Allow-Origin` values, `Access-Control-Allow-Credentials: true`, and HTTP 200 for preflight/credentialed status requests. No wildcard origin was present.
- **HTTPS/cookies/CSRF: PASS** — both custom domains returned HTTPS 200; CSRF bootstrap returned HTTP 200 with Secure `XSRF-TOKEN` and `SameSite=None` platform cookie attributes.
- **Authorization: PASS** — unauthenticated `/api/v1/admin/finance/reconciliation` returned HTTP 401 on both custom domains. Authenticated administrator MFA could not be exercised without a synthetic admin login session, so MFA is not claimed as hosted PASS.
- **Razorpay Test Mode baseline: PASS** — secure vault value resolved in memory, `rzp_test_*` prefix verified, readiness returned 200, and invalid webhook signature returned 401.
- **Full hosted Razorpay acceptance: BLOCKED/PENDING** — the existing script does not perform synthetic booking, payment capture, refund, settlement, or dispute mutations; no such transactions were initiated or claimed.
- **Authenticated admin and full hosted acceptance: BLOCKED** — no approved synthetic administrator credentials/TOTP seed/recovery fixture was available. No public registration, real payment, live payout, or production mutation was attempted. Local payment regression evidence remains PASS; hosted mutation coverage remains pending operator-provided synthetic fixtures.
- **Provisioning blocker confirmed** — the repository’s existing secure bootstrap is initial-admin-only and skips when an ADMIN already exists; it also does not create an `admin_allowlist` entry. No alternate test-account mechanism was found. MFA remains enabled; no bypass, production credential, live payment, or payout was used.
- **Development provisioner implemented, not executed** — `DevelopmentAdminProvisioner` is disabled by default, refuses production profiles, requires an explicit CLI operation and expected database host, reads creation passwords without echo, refuses overwrite/elevation, creates the admin and active allowlist entry transactionally, and disables the account plus revokes sessions for cleanup. Maven compile passed. Hosted Development execution requires operator approval.
- **Provisioner security tests: PASS (4/4)** — production rejection, exact database-host mismatch, duplicate account refusal, and unauthorized non-admin cleanup passed. Neon Development and the recovery branch are ready. Execution remains BLOCKED because the protected local vault has no Development database connection string; no hosted mutation was attempted.
- **Administrator profile repair fix: IMPLEMENTED** — provisioning mutations now run through a separate transactional service and create the required `user_profiles` row. The Development-only `repair-profile` operation validates an ACTIVE verified ADMIN and active allowlist, creates only a missing profile, and is idempotent. Focused provisioning tests pass; hosted repair remains unexecuted.
- **Administrator MFA/profile HTTP regression: PASS** — `AuthIntegrationTest#repairedAdministratorAuthenticatesThroughMfaAndReadsProfile` passed with real TOTP enrollment/confirmation and HTTP 200 `/api/v1/users/me`. Corrected reversed `TokenResponse` fields in MFA controller responses. Hosted repair and hosted Razorpay acceptance remain pending operator execution.
- **Development administrator profile repair: PASS** — operator verified Neon Development `phase05-staging` identity and the repaired existing account/profile (user ID 28), ACTIVE verified ADMIN status, active allowlist, expected email/full name, exit code 0, and normal JPA/Hikari shutdown. No account recreation, password reset, MFA change, or repeated repair was performed.
- **Backend AppSail deployment: PASS; hosted security gate: BLOCKED** — the verified JAR was checksum-validated in the established Docker archive and deployed to Development AppSail `gullygroom-backend`. Post-wake liveness, readiness, status and CSRF were HTTP 200; unauthenticated administrator access was HTTP 401. Approved customer and admin custom-domain preflights returned HTTP 200 without `Access-Control-Allow-Origin` or `Access-Control-Allow-Credentials`, so authenticated MFA and Razorpay hosted acceptance were not executed.
- **Hosted administrator login/dashboard: PASS (operator-confirmed)** — the operator authenticated to the Development administrator account and opened the dashboard through same-origin custom-domain routing. TOTP enrollment/verification remains unclaimed pending confirmation of the actual TOTP challenge.
- **Hosted administrator TOTP/MFA: PASS (operator-confirmed)** — the operator confirmed the actual TOTP challenge and subsequent MFA-protected dashboard access. Initial enrollment is not claimed.
- **Hosted mutation harness: BLOCKED** — the implemented contracts provide visit hold/action, payment verification and webhook processing, but no safe fixture-provisioning API for a verified synthetic customer/owner/salon. Normal registration requires email verification; no approved synthetic customer credentials or fixture identifiers are available. No authentication bypass, direct database mutation or fabricated provider response was used.
- **Hosted acceptance harness: READY / DRY-RUN PASS** — the existing Razorpay script now validates Development scope, uses unique redacted run IDs, verifies the protected `rzp_test_*` key prefix, defaults to dry-run, reports structured PASS/FAIL/BLOCKED/NOT APPLICABLE results, and does not execute mutations without `-Execute`. Dry-run passed readiness, Test Mode and preflight checks; hosted fixtures, MFA challenge and financial acceptance remain unexecuted.
- **Approved Execute run: PARTIAL / BLOCKED** — run `gg-phase07-b0638711746e` passed Development, readiness, Test Mode and preflight checks. No hosted fixtures or financial mutations were executed because the existing harness does not implement those operations; fixture/payment/refund/settlement/dispute results remain BLOCKED/NOT APPLICABLE. No simulated result was marked hosted PASS.
