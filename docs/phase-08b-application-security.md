# Phase 08B — application security and tenant isolation

Local review on `feature/phase-08-security-reliability`, based on Phase 08A checkpoint `3306335e38a53ecec7cbbfbcf969a1ef6d380256`. This is application evidence only. The detailed finding register is [phase-08b-security-findings.csv](phase-08b-security-findings.csv).

## Trust boundaries and authorization matrix

| Operation | Allowed actor and ownership | Tenant and account/session rule | Fresh MFA | Enforcement and negative evidence |
| --- | --- | --- | --- | --- |
| Public directory | Anonymous | Published shop projection only | No | `SecurityConfig`, public directory queries |
| Customer profile, sessions, visits, payments, refunds, reviews, favourites, notifications, disputes | Customer; identity from JWT subject | Active customer; own visit/media/notification IDs; live session | No | `SalonAccess.customer`, scoped visit/payment/review queries, `AuthIntegrationTest`; existing `OperationsTest` customer and payment cases |
| Owner shop, team, invitations, services, assignments, chairs, calendar, reports, media and documents | Owning owner | `shops.owner_user_id`; nested IDs joined or filtered by shop; active owner and live session | No | `SalonAccess.owner/lock`, scoped repositories; `OperationsTest.independentSalonsRejectForeignOwnerStaffAndRevokedMembership`, `scopedOverrides` |
| Staff calendar and actions | Active member for the specific shop/staff ID | `shop_staff.shop_id`, `id`, `user_id`, `status='ACTIVE'`; live session | No | `SalonAccess.member`; two-salon and revoked-membership test |
| Administrator account, shop, finance, dispute and private-document actions | Administrator | Active account, active allowlist, live session, verified MFA | Yes for designated sensitive finance/recovery actions | `JwtUserStatusConverter`, admin MFA and fresh-MFA guards; `AdminMfaSecurityTest` and replacement tests |
| Payment webhook | Provider signature, not a user session | Verified provider event and idempotent visit/payment linkage | No | Existing Razorpay webhook verification and payment regression tests; hosted provider acceptance pending |
| Media storage / background jobs | Server-side ticket or worker claim | Ticket actor, target, expiry and claimed state; private documents scoped to shop/reviewer | No | `MediaLibrary`, `VerificationDocuments`, existing media/document lifecycle tests |

The matrix describes implementation boundaries; individual routes not exercised by Phase 08B tests are recorded as `IMPLEMENTED_UNTESTED`, not a Phase 08B test pass.

## Confirmed defect and fix

**GG-08B-01, high, ordinary access JWT survived logout-all.** `AuthService.logoutAll` revoked the user's refresh sessions, but `JwtUserStatusConverter` checked the `sid` session only inside its ADMIN branch. An already issued CUSTOMER bearer token could therefore call `GET /api/v1/users/me/sessions` after `POST /api/v1/auth/logout-all`. The focused MockMvc regression reproduced HTTP 200 where 401 was required (1 test, 1 failure). The converter now requires an existing, unrevoked, unexpired session for every role before applying the administrator allowlist and MFA checks. The same test then passed; the affected auth and MFA suites passed. This also means rotation/replay revocation invalidates an old access JWT immediately.

**GG-08B-08, medium, changed staff role retained membership authorization.** `SalonAccess.member` checked an active `shop_staff` row and matching actor, but not the actor's current user role. A synthetic STAFF user changed to CUSTOMER while its membership remained active still passed the staff authorization helper. The focused PostgreSQL test reproduced this (1 test, 1 failure). The helper now requires the linked user to be active with STAFF or OWNER role. OWNER remains allowed for the owner's self-membership. The existing JWT converter already rejects a token whose role claim is stale; this fix also closes access after a new CUSTOMER token is issued.

The user confirmed that staff membership access requires a current STAFF or OWNER role, and that immediate revocation requires a live session check for every role despite the additional indexed database read per authenticated request.

## Review by domain

- **Customer:** JWT subject determines the customer in `SalonAccess.customer`; visit hold, payment verification and visit actions bind rows to that actor. Direct HTTP Customer A/B tests cover favourites and the targeted matrix below. Customer A's pending avatar media row is persisted before B's finish/delete attempts; its state remains `PENDING` afterward. Existing booking, refund, review and notification tests provide additional scoped behavior evidence.
- **Owner and staff:** Owner checks join the shop to its owner; staff checks bind shop, membership ID and actor and require active membership. Assignment joins enforce nested shop relationships. Disposable PostgreSQL tests create two independent salons and verify foreign owner reads/writes, foreign staff membership, owner-only access by staff, and inactive membership denial. A direct HTTP Owner A/B test confirms foreign staff read and status mutation are forbidden, the row remains active, and Owner B can read it.
- **Administrator:** Live account status, role, allowlist, session and MFA checks are retained. Existing fresh-MFA reconciliation and replacement paths remain unchanged. Hosted MFA replacement acceptance is still pending.
- **Authentication:** JWT validation uses the configured signature/algorithm, issuer, audience and expiration rules. Refresh tokens are separately hashed, rotated, and revoked on replay; password reset/logout revokes sessions. The Phase 08B fix closes the customer/owner/staff access-token revocation gap.
- **Input and mass assignment:** Sensitive operations use request DTOs and server-derived actor, price, payment and settlement values; reviewed custom queries use bound parameters. No other reproducible mass-assignment or injection defect was confirmed. A complete endpoint-by-endpoint adversarial DTO test matrix remains unexecuted.
- **Media and documents:** Upload ticket actor/target/expiry/claim checks, scoped media queries, private document ownership/reviewer checks, signature validation and no-store private responses were found. Existing lifecycle tests cover core behavior. Hosted storage policy and signed URL behavior require separate hosted evidence.
- **Browser:** Cookie CSRF, configured CORS origins/credentials, cookie SameSite/secure/path configuration, frame denial, content-type and referrer headers are in application configuration. Private media/document responses use no-store. A new global CSP was not introduced because Razorpay/media compatibility requires browser testing. Hosted ingress headers and TLS are unverified.

## Verification

Commands use non-forked Surefire because previous normal Surefire execution exhausted native JVM memory. No Maven/CI configuration was changed.

| Command | Result |
| --- | --- |
| `mvn -q '-Dtest=AuthIntegrationTest#logoutAllInvalidatesCustomerAccessTokenImmediately' -DforkCount=0 test` before fix | Reproduced: 1 test, 1 failure, expected 401, received 200 |
| Same command after fix | PASS: 1 test, 0 failures/errors/skipped |
| `mvn -q '-Dtest=AuthIntegrationTest,AdminMfaSecurityTest' -DforkCount=0 test` | Final PASS: 17 tests, 0 failures/errors/skipped (11 auth, 6 MFA) |
| `mvn -q '-Dtest=OperationsTest#independentSalonsRejectForeignOwnerStaffAndRevokedMembership' -DforkCount=0 test` | PASS: 1 test, 0 failures/errors/skipped |
| `mvn -q '-Dtest=OperationsTest#scopedOverrides+documentHttpAuthorizationAndHeaders+mediaRejectsUntrustedOrExpiredUploads+favouritesAreScopedAndRemovableWhenClosed' -DforkCount=0 test` | PASS: 4 tests, 0 failures/errors/skipped |
| `mvn -q '-Dtest=OperationsTest#formerStaffWithCustomerRoleCannotUseActiveStaffMembership' -DforkCount=0 test` before fix | Reproduced: 1 test, 1 failure, expected access denial but none was raised |
| `mvn -q '-Dtest=OperationsTest#formerStaffWithCustomerRoleCannotUseActiveStaffMembership+independentSalonsRejectForeignOwnerStaffAndRevokedMembership+reassignmentDoesNotGrantPreviousStaffAccess' -DforkCount=0 test` | PASS: 3 tests, 0 failures/errors/skipped; an initial green attempt had a corrected Java text-block syntax error (2 errors) |
| `mvn -q '-Dtest=AuthIntegrationTest#ownerCannotReadOrChangeAnotherSalonsStaffOverHttp' -DforkCount=0 test` | PASS: 1 test, 0 failures/errors/skipped |
| `mvn -q '-Dtest=AuthIntegrationTest#phase08bCustomerAbAndDtoAbuseMatrix+ownerCannotReadOrChangeAnotherSalonsStaffOverHttp' -DforkCount=0 test` | PASS: 2 tests, 0 failures/errors/skipped |
| `mvn -q '-Dtest=AuthIntegrationTest#phase08bCustomerAbAndDtoAbuseMatrix' -DforkCount=0 test` after adding Customer A's media row | PASS: 1 test, 0 failures/errors/skipped |
| `mvn -q '-Dtest=AdminMfaReplacementIntegrationTest#settlementReconciliationRequiresFreshAdministratorMfa' -DforkCount=0 test` | PASS: 1 test, 0 failures/errors/skipped; stale MFA denied, fresh MFA accepted |
| `mvn -q -DskipTests package` | PASS; no production code changed after this build |
| `git diff --check` and targeted sensitive-literal/trailing-whitespace scan of seven intended files | PASS |

## Phase 08B.1 targeted matrix & local closure

- **Customer A/B HTTP authorization matrix (`AuthIntegrationTest.phase08bCustomerAbAndDtoAbuseMatrix`):** Verified authenticated Customer B is denied (4xx/403, or `{"available":false}` on review status) when attempting to delete Customer A's session, cancel/reschedule Customer A's visit, verify Customer A's payment, mark Customer A's notification read, create/view Customer A's visit review, finish/delete Customer A's pending avatar media, or invoke admin dispute triage. Verified DB state (`refresh_sessions`, `gg_visits`, `booking_inbox`, `media_assets`) remained unchanged. Favourites A/B isolation was already verified by `customerCannotReadOrDeleteAnotherCustomersFavourite`.
- **Mass-assignment & DTO abuse matrix:** Verified `PATCH /api/v1/users/me` with injected `role`, `status`, `emailVerified`, and `id` fields ignores unauthorized properties and leaves persisted `users.role`, `users.account_status`, and `users.email_verified` unchanged.
- **Remaining high-risk authorization & session regression:** Verified active CUSTOMER, OWNER, and STAFF sessions succeed on `/api/v1/users/me`, and STAFF is denied (403) on owner-only `/api/v1/owner/shops/{shopId}/documents`. Per-request session validation in `JwtUserStatusConverter` adds one DB lookup per authenticated request; Phase 09 should evaluate caching/indexing without weakening immediate revocation.
- **Phase 08B.1 verification:** `mvn -q "-Dtest=AuthIntegrationTest#phase08bCustomerAbAndDtoAbuseMatrix" -DforkCount=0 test` PASS (1 test, 0 failures/errors/skipped), `mvn -q -DskipTests package` PASS, `git diff --check` PASS.

## Final local closure decision

| Criterion | Status | Evidence and boundary |
| --- | --- | --- |
| Customer A/B direct HTTP ownership | **PASS** | Sessions, visit cancel/reschedule, payment verify, notifications, reviews, favourites, and pending avatar media; persisted session, visit, inbox, favourite and media state checked after denied requests. This is the targeted matrix, not an assertion about every customer route. |
| Owner A/B and staff tenant isolation | **PASS** | Two independent salons; foreign owner read and staff-status mutation denied over HTTP with target row unchanged; direct service tests cover foreign and inactive memberships, nested assignments, and current STAFF/OWNER role. |
| DTO mass assignment | **PASS** | Injected `role`, `status`, `emailVerified`, and `id` into customer profile PATCH; persisted role/status/verification unchanged. |
| Private media and documents | **PASS** | Customer B cannot finish/delete Customer A's real pending avatar row; state remains `PENDING`. Existing scoped document HTTP authorization/header test and media expiry test passed in the four-test scope batch. |
| Financial authorization | **PASS** | Customer B payment verification is denied before signature or provider fetch by `VisitPayments.verify`'s customer-scoped visit lock; visit state unchanged. Customer is denied admin dispute triage. Fresh-MFA settlement reconciliation test denies stale MFA and accepts fresh MFA. No real payment or payout was made. |
| Session regression | **PASS** | Logout-all invalidates the old customer access JWT immediately; affected auth suite, admin security suite, role-change, membership and fresh-MFA tests passed. User approved the per-request live-session check and STAFF/OWNER membership rule. |
| Broader route-by-route HTTP and DTO abuse coverage | **PARTIAL** | The targeted risk matrix passed; exhaustive coverage of every profile, booking, refund, owner and administrator DTO/route is not claimed and is outside this focused local exit gate. |
| Hosted provider, storage, ingress, TLS, WAF and DDoS evidence | **DEFERRED** | Requires authorized hosted work. Phase 07 financial acceptance, hosted MFA replacement and synthetic administrator cleanup remain separate pending gates. |
| Normal forked CI verification | **DEFERRED** | Previous native JVM memory exhaustion required non-forked local Surefire; no CI configuration was weakened. |
| Frontend security tests | **NOT APPLICABLE** | No frontend security files changed in Phase 08B. |
| Hosted operational verification during this local phase | **NOT TESTED** | No hosted services were accessed. This is not a claim of hosted PASS. |

**Phase 08B LOCAL COMPLETE.** All mandatory focused local exit criteria above passed. The documented green runs cover **27 unique test methods and 5 repeated executions, 32 passing executions total**, with 0 failures, 0 errors and 0 skipped in the final green batches. The two pre-fix failing reproductions and one corrected intermediate Java syntax error are separate from the final green count. The package build, combined staged/unstaged diff check and targeted sensitive-file scan passed. Production readiness remains blocked by the deferred gates above. No Phase 08C work was started.
