# Phase 05.13 local integration report

Branch feature/phase-05-booking began at 9615fc9. The detailed [audit](phase-05-13-audit.md) identifies the original source locations. ShopCard restricted its Book link to mock mode. The detail page had a generic booking link after the hours and a read-only public menu. The booking menu flattened staff, services and chairs, lost price and duration information and could not distinguish missing prerequisites. The deployed site's exact data and revision remain unknown.

## Implementation and verification status

| Area | Evidence |
|---|---|
| Discovery and selection | Implemented and browser verified. HTTP cards expose booking, details link a selected service, and the form limits extras to a common barber. It shows starting prices and durations before a server quote. |
| Booking readiness | Implemented and automated test verified. The owner checks active listing, staff, assignments, chairs, opening hours and scheduled shifts. These are prerequisites, not a promise of a slot. Leave, breaks, staff overrides, notice, advance limits and cleanup remain date-specific backend checks. |
| Reservation and checkout | Browser verified using real API calls and mocked provider transport. Reused server pricing, JWT, CSRF, database locks, exclusions, holds and signature verification. Checkout dismissal and failure give retry guidance. Customer cancellation, approval, group and walk-in regression tests run in the backend suite. |
| Inbox and notifications | Implemented and automated test verified. Read state is independent, alerts link to scoped appointments and recurring polling uses revisions. See [the full event matrix and security model](phase-05-13-notification-architecture.md). |
| Email | Automated test verified with a mocked sender. Failure left the booking confirmed and only the failed recipient retried. Brevo responses use provider IDs if available. Real acceptance, delivery and spam placement remain pending. |
| Hosted services | Pending. No connection to Neon, no hosted updates or external transaction. See [sandbox checklist](phase-05-13-hosted-testing.md) and [deployment and rollback instructions](phase-05-13-deployment.md). |
| Out of scope | No browser push, SMS changes, live payments, new reassignment UI or Phase 06. |

## API and migration inventory

- GET /api/v1/visits/options?slug=… returns offers and missing prerequisites for customers. The older menu remains compatible.
- GET /api/v1/visits/readiness/{shop} requires the salon owner.
- GET /api/v1/visits supports visit UUID filtering and scoped first-name display. Existing owner and staff flags remain supported.
- GET /api/v1/notifications and /count, POST /{id}/read, /read-all and /reminders/{enabled} use the signed-in subject under the notifications base path. No arbitrary recipient is accepted.
- POST /api/v1/visits/webhook preserves original-body signature verification. Repeated refund status events are ignored. CAPTURED does not generate another confirmation alert.
- V14 adds inbox, preferences, partial delivery and unread indexes, historical import and transactional fan-out. V15 adds appointment revision tracking and a confirmed-start index. Existing migrations V1–V13 were unchanged.

## Automated evidence

| Command or check | Final result |
|---|---|
| npm ci --no-audit --no-fund | 361 packages installed |
| npm run lint | Zero errors and ten existing Fast Refresh warnings |
| npm run test | 82 passed in eight files |
| npm run build | Production build passed in 1.73 seconds. Entry 429.05 kB, gzip 131.90 kB |
| Bundle inspection | Nine JS files, two /api/v1 occurrences, zero AppSail or catalystserverless matches |
| Maven wrapper clean verify with GG_BROWSER=true | BUILD SUCCESS. 94 passed, zero failures, errors or skips. Includes 49 OperationsTest, four VisitsTest and one browser test |
| Flyway | Disposable PostgreSQL applied all 15 migrations. Existing upgrade test passed |
| Git whitespace | git diff --check passed |

Total 176 passed, including the browser test once. A frontend cleanup regression caused four failures in an intermediate run. Restoring timer cleanup fixed them. The final clean run includes additional refund order, reassignment privacy and decline-release cases.

Playwright drove the built SPA and a same-origin loopback proxy against a random-port Spring server with disposable PostgreSQL and Redis. It signed in two separate customers, browsed the salon list, opened the real menu, selected Trim and Shave and a specific barber, chose an IST time, reserved and submitted a signed mocked ₹5 checkout response. Both 1366 × 850 and 390 × 850 layouts passed the pre-reservation horizontal overflow check. Each customer opened the inbox, marked all read and followed an appointment link. The owner and assigned staff logged in separately and opened confirmed bookings from their dashboards and notification bells. Database assertions checked two CONFIRMED visits and six confirmation inbox rows. This does not validate Razorpay's hosted UI.

The browser test is opt-in. Build the frontend first using the HTTP configuration in the deployment guide. Use a local Edge installation and Playwright Core 1.66.0. From the worktree root the following runs the full automated suite including the browser test.

~~~powershell
$tools = Join-Path $env:TEMP 'gg-booking-browser'
npm.cmd install --prefix $tools --no-audit --no-fund playwright-core@1.66.0
$env:NODE_PATH = Join-Path $tools 'node_modules'
$env:GG_BROWSER = 'true'
Set-Location gullygroom_backend
.\mvnw.cmd clean verify
~~~

## Limitations and performance observations

- React Query uses a foreground count poll every 25 seconds, refresh on focus and failure backoff. The full appointment list refreshes on change and after local actions. It still caps the list at 300 rows with per-visit correlated projections. Deep links constrain the UUID before this cap. Owner configuration requests scale with the number of owned salons.
- Allocation can repeat service assignment lookups across chair candidates. Large salons, concurrent revision updates, reminder backlog and AppSail cold starts need load and latency measurements. No production speed claim is made.
- Order creation, callback evidence retrieval, sync and refund calls can still hold transaction locks during network latency. Provider reconciliation and manual review remain necessary for ambiguous outcomes. The refund queue remains opt-in.
- Email leases reduce duplicate attempts but provider acceptance just before a crash can still produce a retry. Optional reminder preferences apply to email. Existing browser storage and group limitations are described in [the original report](phase-05-completion-report.md).
- The local test uses seeded accounts and fresh schemas. Real salon configuration, actual provider response formats, deployed proxy behavior, hosted task scheduling and delivery are unverified. The existing Zoho sidecar files are local inputs outside this patch.

## File inventory relative to 9615fc9

~~~text
A	docs/phase-05-13-audit.md
A	docs/phase-05-13-notification-architecture.md
M	gullygroom_backend/src/main/java/com/gullygroom/notification/BrevoEmailSender.java
A	gullygroom_backend/src/main/java/com/gullygroom/operations/BookingInbox.java
A	gullygroom_backend/src/main/java/com/gullygroom/operations/BookingOptions.java
M	gullygroom_backend/src/main/java/com/gullygroom/operations/VisitNotifications.java
M	gullygroom_backend/src/main/java/com/gullygroom/operations/VisitPayments.java
M	gullygroom_backend/src/main/java/com/gullygroom/operations/Visits.java
A	gullygroom_backend/src/main/resources/db/migration/V14__recipient_inbox.sql
A	gullygroom_backend/src/main/resources/db/migration/V15__booking_refresh.sql
A	gullygroom_backend/src/test/browser/booking.cjs
A	gullygroom_backend/src/test/java/com/gullygroom/operations/BookingBrowserTest.java
M	gullygroom_backend/src/test/java/com/gullygroom/operations/OperationsTest.java
M	gullygroom_frontend/src/App.jsx
A	gullygroom_frontend/src/Notifications.jsx
M	gullygroom_frontend/src/Visits.jsx
M	gullygroom_frontend/src/components/shared/shell.jsx
M	gullygroom_frontend/src/features/operations/directory.jsx
M	gullygroom_frontend/src/features/public/catalog.jsx
A	gullygroom_frontend/src/lib/api/useInbox.js
A	gullygroom_frontend/src/test/inbox.test.jsx
M	gullygroom_frontend/src/test/operations.test.jsx
M	gullygroom_frontend/src/test/visits.test.jsx
A	docs/phase-05-13-deployment.md
A	docs/phase-05-13-hosted-testing.md
A	docs/phase-05-13-completion-report.md
~~~
