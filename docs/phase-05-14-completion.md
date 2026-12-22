# Phase 05.14 | Salon onboarding and booking readiness

Branch `feature/phase-05-booking` in `gg-booking`, starting at `b11e743`. Local verification only. No Git push, deployment, hosted database access, real payment or external email delivery.

## Findings

The supplied Papermind observations explain the reported empty response. We did not inspect that tenant or its history. A particular person's clicks cannot be established from those rows.

* V4 line 8 deliberately defaults staff to non-bookable. Invitations insert a staff membership without opting it into booking. An owner can also create a profile and leave the checkbox unchecked. The old owner form said “Include in operational checks”. It submitted the checkbox as a boolean. The assignment form likewise sent false for an unchecked checkbox. In V4 the assignment column is required and **has no default**. Saving an inactive assignment was possible through the UI.
* The schedule is a separate, versioned staff resource. Salon hours alone do not constitute consent to work a shift. The previous schedule editor copied one weekday to other days but did not import business intervals.
* `AssignmentService.offers` and `DirectoryController.staff` require active eligible relationships and a shift. `BookingOptions` previously only returned eligible offers and global missing messages. `Visits.jsx` derived the selectable service list from those offers. A perfectly valid active service could disappear, even if only one of several services was unstaffed. Neither an active chair nor publication fixes this relationship.
* A second, independently reproduced failure appeared on this India-time JVM. Fresh API business hours of 09:00–18:00 round-tripped through JPA as 09:00–18:00, while PostgreSQL TIME contained 03:30–12:30. The editor submitted 09:00–18:00 and `ScheduleService.replace` returned 422 (“Each shift must fit inside salon opening hours.”). The JPA UTC JDBC setting and the direct JDBC LocalTime reader disagreed. Explicit `SqlTypes.LOCAL_TIME` on business interval and special holiday times preserves the local clock. Afterward the same UI saved seven shifts, and the test independently asserted PostgreSQL held 09:00–18:00. We have no evidence of this offset in hosted Papermind.

## Behavior and contracts

* The submission screen points to booking setup. The dashboard shows each salon separately, with a seven-step progress bar, publication, eligibility, acceptance policy, affected services and links scoped to the salon. Owners choose self-service or invitations. Creating a profile does not silently enable it. Accepted staff must be enabled and assigned. Service links require an explicit choice on creation. The existing owner profile is identified without disclosing a user ID. The one-current-workplace rule remains.
* Copy salon business hours drafts weekly shifts from every open interval, including split days. Replacing existing weekly shifts and breaks requires confirmation. Date overrides survive. Owners must explicitly save. No automatic synchronization occurs on later edits. The versioned schedule PUT retains its ownership, interval and reserved-visit validations.
* All paths below are relative to `/api/v1`. The owner GET `/visits/readiness/{shop}` keeps its string-array response. New owner GET `/visits/readiness/{shop}/details` returns `published`, `ready`, `instant`, `ownerProfile`, checks with code, ready, message and navigation target, and option details. Codes are PUBLICATION, SERVICES, BOOKABLE_STAFF, CHAIRS, HOURS, ASSIGNMENTS and SHIFTS. A failed check's message describes its remedy or missing condition. The owner staff list adds `self`.
* Customer GET `/visits/options?slug=…` retains offers and missing, and adds `unavailable` with service ID, treatment, code and message. Public GET `/shops/{slug}/services` adds `unavailableReason` to active services. No private schedules, identities or staff notes are published. The public menu and authenticated picker explain unavailable services. Authentication errors, network failures, loading and empty lists have separate UI states.
* The server derives readiness at read time in a consistent snapshot. Operations mutations invalidate the related queries. No readiness flag is stored. One configured service can open bookings while others remain unavailable. Instant acceptance only controls the approval step. Readiness is structural. It cannot promise a slot on a given date. Availability, breaks, dated overrides, notice, leave, price and fee rules, chair blocks, simultaneous demand and customer conflicts remain subject to the existing allocation engine. A previously loaded customer page may require a refresh after another user edits configuration. The server checks eligibility again when placing a hold.
* Under the existing salon row lock, resource changes inspect upcoming reservations including live requests, payment holds, confirmations and active visits. Removing a booked staff member, chair, service or assignment is rejected, including secondary service items. Business-hour and holiday writes validate the resulting calendar including cleanup before commit. Timezone changes and archival require resolving outstanding reservations. The existing schedule replacement guard is conservative and can also reject compatible edits while visits remain. Existing payment, refund, notification, rate-limiting, authentication and authorization paths stay in place.

## Verification

The new test starts its own PostgreSQL 17.12 and Redis 7.4.12 Testcontainers. Flyway runs from empty through V15. Only the application admin bootstrap uses a generated test password. Email delivery terminates in a temporary test mailbox. Browser traffic is restricted to the loopback proxy. The test obtains real CSRF tokens and authenticates with normal accounts. No SQL configures users, services, eligibility, appointments or payments. A read-only final assertion checks the stored clock. The older seeded regression browser test is separate.

1. Playwright API requests register the owner, retrieve the real challenge from intercepted email, verify it, log in, create the salon and address, set business hours, submit, authenticate the admin and approve. Published-but-incomplete is checked.
2. Edge at 390 px creates the owner barber from the checklist. API calls create a service and chair and an inactive assignment. The UI activates the assignment, imports shifts and saves. The test verifies owner-only readiness, seven weekly shifts, a full checklist and no horizontal overflow.
3. A second registered and verified staff account accepts an invitation by code. The owner configures that barber via the APIs. The scenario checks multiple eligible barbers, an unassigned second service, an excluded barber and access denial. A customer signs up and verifies email. A stale quote is retried after disabling its barber.
4. The customer uses the mobile public menu, service picker, named barber, date, slot, hold and simulated Razorpay checkout. The test gateway returns a captured test payment, while normal application callback signature and payment verification execute. The browser sees Confirmed. Each of three independent authenticated notification inboxes must report CONFIRMED with the correct audience. In an owner-only salon V14 deduplicates inbox recipients by user.
5. Conflicting resource edits and calendar changes must fail. Tests verify readiness survives. Separate seeded browser coverage exercises desktop and mobile bookings and notification navigation. This is combined API and UI coverage. Registration, approval and some setup operations use HTTP clients rather than clicking every form. No real provider delivery, remote performance or hosted startup claim follows from these tests.

| Check | Local result |
| --- | --- |
| Maven offline verify with GG_BROWSER=true | BUILD SUCCESS in 3 min 05 s. 95 passed, 0 failures, errors or skips |
| Fresh onboarding test | 19.56 s. API and Edge mobile journey passed, with 403 tenant/role denials, stale hold 409 and calendar rollback |
| Existing seeded browser regression | 31.41 s. 1366 px and 390 px passed |
| Vitest with two workers | 89 passed across 8 files |
| Frontend production build | Passed in 1.20 s |
| ESLint | 0 errors, 10 existing Fast Refresh warnings |
| Total automated tests | 184 passed, including both browser tests |
| Git diff whitespace check | Passed |

The local test run emitted Netty listener shutdown errors during container teardown. No test failed or skipped in Maven. A frontend rerun initially exposed a missing query provider in the isolated Visits test harness. It now mounts the application provider and includes a policy invalidation test. The final frontend run passed all eight files.

Implementation commits are `dbc8194` (backend), `1722839` (frontend and UI tests) and `3feb8a6` (browser fixtures and journey).

## Reproduction and release

From the worktree root in PowerShell, with Docker Desktop, Java 21, Node, Edge and frontend dependencies available. The local Maven cache was populated. Install the Playwright dependency in a separate tools folder if missing. The offline Maven switch can be removed on a new machine with access to dependencies.

~~~powershell
$root = (Get-Location).Path
$tools = "$env:TEMP/gg-phase04-tools"
if (!(Test-Path "$tools/node_modules/playwright-core")) {
  npm.cmd install --prefix $tools --no-audit --no-fund playwright-core@1.66.0
}
$env:NODE_PATH = "$tools/node_modules"
$env:GG_BROWSER = 'true'
$env:VITE_DATA_MODE = 'http'
$env:VITE_API_BASE_URL = '/api/v1'
$env:VITE_BASE_PATH = '/'
Set-Location "$root/gullygroom_frontend"
foreach ($task in 'build','test','lint') {
  npm.cmd run $task
  if ($LASTEXITCODE) { throw "Failed $task" }
}
Set-Location "$root/gullygroom_backend"
.\mvnw.cmd -o -ntp verify
if ($LASTEXITCODE) { throw 'Verification failed' }
Set-Location $root
~~~

No migration or backfill is required. V1–V15 are untouched. Do not mass-enable barbers, assignments or shifts. For an existing salon use the owner checklist and confirm actual availability with each barber. Before rollout review existing local times with the owner, particularly if a non-UTC host previously wrote them. Existing stored clock values have no original timezone provenance. Do not blindly offset them. Re-enter affected hours through the authenticated UI after checking appointments.

**Only after separate release approval.** Use the existing staging project, AppSail service and Slate site. Confirm the V7 build prerequisites including the trusted local `gullygroom-backend:zoho-v5` base and the pre-existing untracked `gullygroom_backend/diagnostics/metrics.awk` referenced by Dockerfile.zoho. The latter is outside this change and must be independently reviewed and supplied for a clean checkout. Keep prod profile, existing secure cookies, CSRF, database and Redis settings, test-mode payment keys and staging delivery controls. Never enable bootstrap or demo runners on staging. Keep the established nginx external port 9000 and Spring loopback port 8080. Do not replace a working hosted runtime until startup behavior is verified.

~~~powershell
$root = (Get-Location).Path
$project = Read-Host 'Approved staging project ID'
$api = Read-Host 'Existing staging AppSail service'
$web = Read-Host 'Existing staging Slate service'
if (!$project -or !$api -or !$web) { throw 'Missing target' }
Set-Location "$root/gullygroom_backend"
if (!(Test-Path diagnostics/metrics.awk)) { throw 'Missing reviewed build input' }
$sha = (Get-FileHash target/gullygroom-backend-0.1.0-SNAPSHOT.jar).Hash.ToLowerInvariant()
$image = "gullygroom-backend:phase514-$(git rev-parse --short HEAD)"
docker build --platform linux/amd64 --pull=false -f Dockerfile.zoho --build-arg "APP_SHA256=$sha" -t $image .
if ($LASTEXITCODE) { throw 'Build failed' }
$archive = Join-Path (Resolve-Path target).Path 'phase514.tar'
docker save -o $archive $image
if ($LASTEXITCODE) { throw 'Archive failed' }
~~~

Verify this image on disposable infrastructure first. After approval of the staging target and image, run the backend command only.

~~~powershell
catalyst.cmd deploy appsail --project $project --name $api --source "docker-archive://$archive" --port 9000
if ($LASTEXITCODE) { throw 'Stop before frontend deployment' }
~~~

Require V15 validation, Spring startup, healthy readiness and a successful public directory read. Confirm unauthenticated owner access fails. Verify the intended revision and linked Slate build environment use HTTP mode, same-origin /api/v1 and SPA fallback. If Slate builds from Git, a separately approved push of this revision is required first.

~~~powershell
Set-Location "$root/gullygroom_frontend"
catalyst.cmd deploy slate $web --project $project -m "Salon onboarding and readiness 05.14"
if ($LASTEXITCODE) { throw 'Check Slate deployment' }
Set-Location $root
~~~

Check the owner checklist, unavailable service messaging and protected endpoints before authorizing any staging writes. Stop on startup stalls or unexpected configuration. Roll back the frontend and backend to the previously verified compatible pair, keep V15 intact and review any edited wall-clock hours before reopening. No container build, upload, deployment or hosted smoke test was performed in this phase.

## Changed files

- `gullygroom_backend/src/main/java/com/gullygroom/operations/AssignmentService.java`
- `gullygroom_backend/src/main/java/com/gullygroom/operations/BookingOptions.java`
- `gullygroom_backend/src/main/java/com/gullygroom/operations/BookingReadiness.java`
- `gullygroom_backend/src/main/java/com/gullygroom/operations/CatalogService.java`
- `gullygroom_backend/src/main/java/com/gullygroom/operations/ChairService.java`
- `gullygroom_backend/src/main/java/com/gullygroom/operations/DirectoryController.java`
- `gullygroom_backend/src/main/java/com/gullygroom/operations/Responses.java`
- `gullygroom_backend/src/main/java/com/gullygroom/operations/SalonAccess.java`
- `gullygroom_backend/src/main/java/com/gullygroom/operations/TeamService.java`
- `gullygroom_backend/src/main/java/com/gullygroom/shop/ShopBusinessInterval.java`
- `gullygroom_backend/src/main/java/com/gullygroom/shop/ShopHoliday.java`
- `gullygroom_backend/src/main/java/com/gullygroom/shop/ShopOwnerService.java`
- `gullygroom_backend/src/test/browser/booking.cjs`
- `gullygroom_backend/src/test/browser/onboarding.cjs`
- `gullygroom_backend/src/test/java/com/gullygroom/operations/BookingBrowserTest.java`
- `gullygroom_backend/src/test/java/com/gullygroom/operations/OnboardingBrowserTest.java`
- `gullygroom_frontend/src/App.jsx`
- `gullygroom_frontend/src/Visits.jsx`
- `gullygroom_frontend/src/features/operations/common.jsx`
- `gullygroom_frontend/src/features/operations/directory.jsx`
- `gullygroom_frontend/src/features/operations/panels.jsx`
- `gullygroom_frontend/src/features/operations/readiness.jsx`
- `gullygroom_frontend/src/features/operations/resources.jsx`
- `gullygroom_frontend/src/features/operations/schedule.jsx`
- `gullygroom_frontend/src/features/workspace/owner.jsx`
- `gullygroom_frontend/src/test/operations.test.jsx`
- `gullygroom_frontend/src/test/visits.test.jsx`
- `docs/phase-05-14-completion.md`
