# GullyGroom Targeted Functional Findings

**27 December implementation checkpoint:** The administrator MFA replacement and protected security-settings UI described below were subsequently implemented, with V51 persistence. The original static findings are retained as historical evidence. The complete replacement integration class passed 17/17 under non-forked PostgreSQL/Redis execution, including rollback, failed-attempt persistence, rate limiting and audit redaction. Hosted financial acceptance remains deferred. See `phase-07b-admin-security-settings.md` for actual results.

Static source investigation only, 27 December 2026. No application code, database, hosted service, credentials, tests, builds or deployments were changed or executed.

## 1. Corrected API mapping result

The previous 153-row inventory was incomplete because it enumerated only files ending in `Controller.java`. A source-wide annotation scan found **202 method mappings**: GET 83, POST 76, PUT 21, PATCH 10, DELETE 12. The missing 49 mappings are primarily in package-private REST controllers whose files are named after domain services: `Visits.java`, `VisitPayments.java`, `Favourites.java`, `BookingInbox.java`, `Reviews.java`, `ReviewDiscussion.java`, and `PublicReviews.java`.

Important omitted mappings:

| Family | Actual paths | Source |
|---|---|---|
| Booking/availability | POST `/api/v1/visits/slots`, `/quote`, `/`, `/group`; GET `/api/v1/visits`; POST `/api/v1/visits/{id}/{action}` | `operations/Visits.java:138-524` |
| Payment | POST `/api/v1/visits/{id}/verify`; POST `/api/v1/visits/webhook` | `operations/VisitPayments.java:51-72` |
| Favorites | GET `/api/v1/favourites`, GET `/membership`, PUT/DELETE `/favourites/{slug}` | `operations/Favourites.java:23-72` |
| Reviews | GET/PUT/POST `/api/v1/reviews/visits...`, PUT/DELETE `/api/v1/reviews/{id}` | `operations/Reviews.java:16-38` |
| Review discussion/moderation | reply, report, appeal, owner, eligibility, queue and decision paths | `operations/ReviewDiscussion.java:68-203` |
| Public reviews | GET `/api/v1/shops/{slug}/reviews` | `operations/PublicReviews.java:8-29` |
| Notifications | count, history, paging, read, read-all, optional preferences and reminders | `operations/BookingInbox.java:8-100` |

The corrected endpoint CSV now includes these rows and reconciles to 202 source mappings. Constants such as `ROOT`, `PERSON` and `SELF` are retained as source expressions where safe static concatenation is not available; their values are declared in the same source files.

## 2. Administrator MFA replacement/recovery

**Finding: CONFIRMED_PRODUCT_GAP (P1), administrator security settings.**

Evidence:

- `AdminMfaService.startEnrollment` rejects an enabled credential: `AdminMfaService.java:103-108`.
- `confirmEnrollment` also rejects enabled credentials: `AdminMfaService.java:130-133`.
- `verifyRecoveryCode` marks one recovery code used, revokes all sessions, and creates a new MFA-verified session; it does not replace the authenticator: `AdminMfaService.java:186-220`.
- `regenerateRecoveryCodes` requires fresh MFA but only replaces recovery codes: `AdminMfaService.java:233-241,259-270`.
- No controller mapping or service method exists for authenticator replacement, cancellation or old-secret invalidation.
- `gullygroom_admin/src/App.tsx` exposes login, recovery and workspace routes but no administrator security/MFA replacement settings route.

Conclusion: an enrolled administrator cannot securely replace a lost/rotated authenticator through a supported workflow. Recovery works only when a recovery code is available; when both authenticator and recovery codes are lost, no supported self-service recovery path is present. This is not an MFA bypass issue.

### Proposed safe batch

Add a protected, fresh-MFA administrator replacement flow, preferably under `/api/v1/admin/mfa/replacement`:

1. `POST /start` — requires ADMIN, allowlist and either current fresh TOTP or a recovery-authorized replacement session; creates a short-lived server-side challenge, preserving the existing credential.
2. `POST /confirm` — accepts only the challenge ID and new TOTP code, atomically enables the new encrypted secret, invalidates old recovery codes, revokes prior sessions, issues a new MFA-verified session and records an audit event.
3. `POST /cancel` — expires the pending challenge without changing the active credential.

The challenge must be bound to user/session, single-use, rate-limited, expiring, and stored without plaintext TOTP secrets. A recovery-code path must be explicitly marked as replacement authorization and consume the code. The old authenticator remains active until confirmation succeeds. No database migration is needed if an existing credential/challenge table can safely represent pending replacement; otherwise add a narrowly scoped challenge table.

Required tests: current-TOTP replacement, recovery-authorized replacement, invalid/expired/replayed challenge, old-secret rejection after confirmation, old recovery-code invalidation, session revocation, rate limiting, audit event, cancellation and concurrent confirmation.

## 3. Frontend API reconciliation

The previous 87-row matrix counted refetch/cache calls. Production request wrappers are concentrated in `gullygroom_frontend/src/lib/api/client.js` and `gullygroom_admin/src/lib/api/client.js`, with feature calls in `src/features/**` and domain clients such as `lib/favourites.js`. Test assertions and `refetch()` calls are not API contracts.

Confirmed mappings from source inspection:

- booking wizard calls `/visits/slots`, `/visits/quote`, hold and action paths through the operations API;
- favourites calls `/favourites`, `/favourites/membership` and `/favourites/{slug}`;
- notifications calls `/notifications`, `/notifications/count` and read mutations;
- review components call `/reviews`, `/reviews/visits/{visit}`, eligibility, replies and moderation paths;
- finance dashboard calls `/admin/finance/*` paths declared by the admin finance controllers;
- session controls call `/users/me/sessions` and delete individual sessions.

No definite request-method or field mismatch was established statically in this targeted pass. The corrected frontend matrix should be regenerated from request-wrapper call sites if a release artifact needs exact payload/response schemas; cache-only rows must remain excluded.

## 4. Favorites, reviews and notifications

| Feature | Classification | Evidence |
|---|---|---|
| Favorites | COMPLETE_STATIC | `Favourites.java` persists `customer_favourites`; frontend `lib/favourites.js` lists, checks membership, adds/removes and scopes to signed-in customers. |
| Reviews | COMPLETE_STATIC / RUNTIME_VERIFICATION_REQUIRED | `Reviews.java`, `ReviewDiscussion.java` and `PublicReviews.java` cover eligibility, submission, edit/delete, replies, reports, appeals, moderation and public aggregation; media review-photo routes exist. |
| Notifications | COMPLETE_STATIC / RUNTIME_VERIFICATION_REQUIRED | `BookingInbox.java` provides history/count/page/read/read-all/preferences; `VisitNotifications.java` schedules delivery. Retry/provider failure behavior remains runtime evidence work. |

No confirmed missing endpoint was found for these features. The earlier “favorites optional” statement was an audit defect and has been corrected.

## 5. Administrator frontend duplication

The administrator bundle imports some shared public/customer/owner components (`features/public/catalog.jsx`, `features/workspace/customer.jsx`, `VisitReview.jsx`, `SavedList.jsx`, `Reputation.jsx`) through shared workspace/operations modules. `App.tsx` route guards administrator routes with `RequireRole('ADMIN')`; the inspected route table does not expose customer account routes as administrator routes. These files are **shared functionality**, not proven unused code. No deletion is proposed. A bundle/dependency graph would be required before classifying any duplicate as unreachable legacy code.

## 6. Background jobs and reliability

Concrete registrations found:

- `VisitExpiry.release`, every 30 seconds: `VisitExpiry.java:17-18`.
- `RefundQueue.dispatch`, every 60 seconds: `RefundQueue.java:29-31`.
- `VisitNotifications.send`, every 60 seconds: `VisitNotifications.java:28-29`.
- Additional scheduled media, offer, salon-offer, retention and document jobs are registered in their service classes.

These are implemented, not missing. Static inspection did not prove distributed locking or multi-instance coordination for every job; that is `RUNTIME_VERIFICATION_REQUIRED`, not a confirmed defect. Provider retry and failure recovery likewise require bounded runtime evidence. No change is recommended without a reproduced duplicate-processing or lost-job case.

## 7. Actual booking/payment states

The source-backed visit flow is:

`REQUESTED -> CONFIRMED`, or `REQUESTED -> PAY -> CONFIRMED`; deadline expiry can produce `EXPIRED`. Payment verification updates `gg_visits`, records `visit_attempts`, captures ledger entries, and late/duplicate captures queue refunds (`VisitPayments.java:51-72` and payment service implementation). Refund rows have independent statuses and are processed by `RefundQueue`; settlement/reconciliation has separate admin/provider paths.

The simplified prior sequence should not be treated as a single state machine. Booking, payment attempt, refund, ledger and settlement records are separate state domains. The implementation uses database updates, unique/idempotency checks and transactional service boundaries; exact concurrency behavior remains local-test/hosted-acceptance evidence, not a new source-confirmed defect.

## Confirmed backlog and implementation batches

1. **P1 — MFA replacement:** implement the secure replacement design above, then run the targeted security tests. This is the only confirmed product gap from this investigation.
2. **P2 — Frontend contract catalog:** mechanically extract only production request-wrapper calls and map payload/response DTOs; fix only reproduced mismatches.
3. **P2 — Reliability evidence:** targeted multi-instance/job retry tests for expiry, refunds and notifications; do not alter scheduling preemptively.
4. **Separate acceptance track:** hosted Razorpay Test Mode acceptance remains pending and is not counted as an implementation gap.

## Final classification

- CONFIRMED_PRODUCT_GAP: administrator authenticator replacement/recovery completion path and corresponding frontend settings UI.
- CONFIRMED_AUDIT_DEFECT: prior 153-endpoint count and “favorites optional” classification.
- COMPLETE_STATIC: booking/payment/favorites/reviews/notifications mappings and core scheduled jobs are present.
- RUNTIME_VERIFICATION_REQUIRED: provider failure retries, distributed job coordination, complete frontend contract execution and hosted financial acceptance.
- CONFIRMED_UNUSED_CODE: none proven.
- OPTIONAL_SCOPE: no new optional features added by this investigation.
