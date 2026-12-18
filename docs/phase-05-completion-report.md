# Phase 05 local completion report

## Scope and decisions

Work continued from 194590c on feature/phase-05-booking in gg-booking. The [checklist](phase-05-booking-plan.md) follows twelve incremental checkpoints. This is local automated verification. Manual end-to-end checks, real provider traffic, cloud database changes, publication, merge and deployment were excluded.

- Customers can select multiple services, choose four barber preferences, review server-priced times, reserve, pay through the test integration, reconcile, reschedule, cancel and rebook. The list shows timelines, deadlines and refund status.
- Owners manage approval mode, slot interval, notice, advance horizon, grace, alternate suggestions and appointments. Staff see assigned work and report attendance, completion and delays. Owners can delegate reception access without giving staff owner authority.
- Groups reserve in one transaction. The primary pays one fee. Sequential guests wait for cleanup. Parallel guests need independent staff and chairs. Walk-ins and offline retries share resource checks.
- Booking changes and payment events feed persistent notifications. Optional email and test refunds are disabled by default. The demo uses synthetic accounts and a private local password.

See the [endpoint inventory](phase-05-api-contract.md) and [booking and payment state diagrams](phase-05-booking-architecture.md). The [environment and Razorpay setup](phase-05-razorpay-setup.md) includes the deferred manual checklist. The [test guide](phase-05-testing.md) includes local credentials policy and startup prerequisites.

## Database

| Migration | Change |
|---|---|
| V7 | Preserve V6 PAY and DONE, rebuild half-open exclusions for expanded lifecycle, add line items, history, deadlines and shop rules |
| V8 | Attempts, webhook digests, refunds and reconciliation indexes |
| V9 | Same-salon group reference and transactional state propagation |
| V10 | Durable notifications and reminder deduplication |
| V11 | Block conflicting staff leave and chair maintenance |
| V12 | Replace the V4 infinite-date index expression with distinct weekly and dated GiST exclusions |
| V13 | Opt-in staff reception authority and revocation on identity or status changes |

V1–V6 remain unchanged. The seed expansion reproduced PostgreSQL's “cannot subtract infinite dates” during a GiST page split. V12 preserves the non-overlap rule and avoids that sentinel. Legacy line-item imports reconstruct price and duration from visit fields and use the current service name.

## Security and consistency

JWT subject checks, tenant membership, owner authorization and scoped reads restrict object access. Reception only permits walk-in registration and menu lookup. The existing Redis limiter covers authenticated booking writes. A customer has one open hold, up to three future confirmed bookings at hold creation and a twelve-request hourly hold cap. Backend repricing, request fingerprints, short deadlines, row locks and GiST constraints guard stale and concurrent writes. Webhooks use raw signed bytes and durable deduplication. Customer callbacks require server-side evidence. Refund submission uses a stable provider idempotency key.

## Verification

| Command | Final local result |
|---|---|
| Backend `.\mvnw.cmd clean verify` | BUILD SUCCESS. 85 tests, zero failures, errors or skips. Includes 41 OperationsTest and 4 VisitsTest cases |
| Frontend `npm test` | 80 passed across 7 files |
| Frontend `npm run lint` | Zero errors, ten pre-existing Fast Refresh mixed-export warnings |
| Frontend `npm run build` | Vite succeeded. Entry 421.95 kB and owner chunk 427.16 kB |
| Git diff whitespace check | Passed against the initial checkpoint |

Total 165 automated tests passed. Flyway applied V1 through V13 to disposable PostgreSQL.

The clean build initially exposed six MVC slice errors because the booking interceptor eagerly required a salon service. It now resolves dependencies only on relevant requests. Existing error-handler tests remain enabled. Earlier focused runs verified the parallel customer race, separate chair, staff and customer constraints, conflicting group rollback, approval and hold expiry, cancellation, duplicate captures, webhook signatures and replay. All gateway calls in the tests used mocks.

## Open decisions and limitations

1. Approve the default ₹5 credited fee, one fee per group, full refund for pre-start cancellation by either party, and no automatic no-show refund. Confirm eligibility windows before enabling dispatch. The current service model has no discount program.
2. A primary booking uses one barber for all items. Groups use greedy allocation in participant order. Another ordering may be feasible when the current one fails. Guests are identified by name, without linked customer accounts. Group changes require cancellation and rebooking.
3. No overnight shifts. Schedule replacement blocks edits while live appointments exist, including unrelated weekday edits. Check holiday, employment and service changes against existing appointments. Delay reports give an impact warning without moving other appointments. The dashboard filters the nearest 300 rows.
4. Provisional walk-ins use account- and shop-scoped browser storage. Names and optional phones remain on the device until acceptance or discard. Use a private device. An open calendar retries on reconnect. A fresh offline load still requires cached application and menu access.
5. Payment reconciliation is on demand through sync and signed events. REVIEW, failed refunds and missing terminal events need operational review. Network calls use bounded timeouts but may hold row locks. Email is opt-in and best effort. SMS remains disabled. The recovery test recreates the expiry worker over persisted data without a process restart.
6. No load test, provider sandbox, real notification delivery, mobile browser exercise or production rehearsal is included. The automated results alone do not establish production readiness.

## Prerequisites for a later authorized release

Verify Java 21, PostgreSQL 17 with btree_gist, Flyway history, Redis, secure application secrets and matching frontend configuration. Rehearse backups, restore and exclusion-index rebuild timing on an isolated representative copy. Check legacy invitations, staff identities, existing PAY and REQUESTED rows, provider order ownership and refund queues. Review HTTPS, cookies, CORS, webhook forwarding and raw-body preservation. Keep demo mode off outside local development. Complete the separate sandbox checklist before considering release. For rollback, pause writes and reconcile provider activity first. Old binaries cannot safely consume all new states and nullable customer rows. Prefer a forward fix or a rehearsed restore with payment reconciliation.

## Changed files since 194590c

~~~text
A	docs/phase-05-completion-report.md
A	docs/phase-05-api-contract.md
A	docs/phase-05-booking-architecture.md
A	docs/phase-05-booking-plan.md
A	docs/phase-05-razorpay-setup.md
A	docs/phase-05-testing.md
M	gullygroom_backend/.env.example
A	gullygroom_backend/src/main/java/com/gullygroom/operations/Allocation.java
A	gullygroom_backend/src/main/java/com/gullygroom/operations/BookingDemo.java
A	gullygroom_backend/src/main/java/com/gullygroom/operations/RazorpayGateway.java
A	gullygroom_backend/src/main/java/com/gullygroom/operations/RefundQueue.java
M	gullygroom_backend/src/main/java/com/gullygroom/operations/SalonAccess.java
M	gullygroom_backend/src/main/java/com/gullygroom/operations/ScheduleService.java
A	gullygroom_backend/src/main/java/com/gullygroom/operations/VisitActions.java
A	gullygroom_backend/src/main/java/com/gullygroom/operations/VisitExpiry.java
A	gullygroom_backend/src/main/java/com/gullygroom/operations/VisitLimits.java
A	gullygroom_backend/src/main/java/com/gullygroom/operations/VisitNotifications.java
A	gullygroom_backend/src/main/java/com/gullygroom/operations/VisitPayments.java
M	gullygroom_backend/src/main/java/com/gullygroom/operations/Visits.java
M	gullygroom_backend/src/main/java/com/gullygroom/security/SecurityConfig.java
M	gullygroom_backend/src/main/resources/application.yml
A	gullygroom_backend/src/main/resources/db/migration/V10__visit_notifications.sql
A	gullygroom_backend/src/main/resources/db/migration/V11__protect_reserved_resources.sql
A	gullygroom_backend/src/main/resources/db/migration/V12__finite_schedule_indexes.sql
A	gullygroom_backend/src/main/resources/db/migration/V13__walk_in_authority.sql
A	gullygroom_backend/src/main/resources/db/migration/V7__booking_lifecycle.sql
A	gullygroom_backend/src/main/resources/db/migration/V8__booking_payments.sql
A	gullygroom_backend/src/main/resources/db/migration/V9__group_lifecycle.sql
M	gullygroom_backend/src/test/java/com/gullygroom/operations/OperationsTest.java
M	gullygroom_backend/src/test/java/com/gullygroom/operations/VisitsTest.java
M	gullygroom_frontend/src/App.jsx
M	gullygroom_frontend/src/Visits.jsx
A	gullygroom_frontend/src/WalkIn.jsx
A	gullygroom_frontend/src/test/visits.test.jsx
~~~
