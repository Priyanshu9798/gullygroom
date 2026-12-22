# Phase 05.14 pre-deployment acceptance

Local decision: **Pass for local acceptance, eligible for a separately approved staging rollout**. Staging deployment still requires explicit approval. No hosted service or hosted database was accessed. No real payments or emails were sent. This audit does not cover 05.15 or 06.

## Scope and commit findings

* Original branch `feature/phase-05-booking` in gg-booking. Expected and observed input HEAD `d3c376fa60e921e9ebf39d5051392ee90a51f53d`. Reviewed the 28-file change from `b11e743` through this point.
* `dbc8194` — Backend. BookingOptions still authenticates customer and owner roles separately. The details endpoint checks active ownership before reading. DirectoryController only exposes active shops and allowlisted fields with a reason. The staff list adds a self flag without exposing the owner ID. BookingReadiness uses shop-scoped joins and a repeatable-read snapshot through the controllers. Staff, catalogue, assignment and chair writes lock the salon and inspect affected reservations. Calendar validation checks post-edit hours in the salon zone and rolls back conflicts. Holds and reschedules still quote through Allocation under a salon lock. No second booking engine was introduced.
* `1722839` — Frontend. Checklists, explicit selections and schedule drafts address the missing steps. The old form used an unclear bookability label and an unchecked assignment submitted false. V4 explicitly defaults staff bookability to false, while assignment active is required with no default. The previously offer-only customer list hid services with no qualifying barber. Consent and eligibility should remain explicit. A published salon with a chair and service can legitimately remain unbookable. Automatic acceptance has a separate effect. The supplied Papermind observations are consistent with that path. The original user's clicks cannot be reconstructed.
* `3feb8a6` — Tests. The fresh scenario uses the real APIs for registration, OTP verification from a temporary test mailbox, salon setup, approval, invitation and some resource edits. Edge exercises owner setup, assignments, copied shifts and customer checkout. It uses a generated password, actual session protections, mocked provider responses and signed payment verification. The legacy seeded scenario runs separately. No manual SQL configured this salon.
* `d3c376f` — Documentation correctly flagged an untracked dependency. Dockerfile.zoho explicitly copied diagnostics/metrics.awk and the Docker ignore file allowed it. Git had no copy. A fresh checkout of that revision lacked the build input. The earlier completion report describes the state before this audit.
* `5a4287c1332233032e9c01f38a961d8c3c0700c1` — Build correction. Added only `gullygroom_backend/diagnostics/metrics.awk`, a source reader of selected process and cgroup counters. No probes, generated output or environment files added.
* `260177b003119cf6bf71e2e5d246198fbdc9a6e8` — Added `docs/phase-05-14-hours-review.sql` and `gullygroom_backend/src/test/browser/image-acceptance.cjs`. Extended `src/test/browser/onboarding.cjs` and `src/test/java/com/gullygroom/operations/{OnboardingBrowserTest,OperationsTest}.java` under the backend. The optional image exercise uses an immutable local image ID, disposable PostgreSQL fixture, isolated password-protected Redis and an internal Docker network. The remaining change is this report. Application code, frontend runtime and Docker inputs match the clean build.
* Reviewed changed paths and searched added lines for common credential, key and authenticated database URL patterns. Inspected final image environment names and searched image history for common secret markers. No matches suggesting committed credentials. This targeted check cannot prove absence of arbitrary secrets in all dependencies. Existing unrelated untracked worktree files were excluded.

## Timezone evidence

Phase 05.14 previously reproduced a 422 when 09:00–18:00 business hours read through JPA had persisted as 03:30–12:30 on an India-time JVM. The application configures Hibernate JDBC UTC. A timezone-adjusted JDBC TIME binding of local clocks disagreed with direct JDBC LocalTime reads by scheduling. ShopBusinessInterval.java lines 34–38 and ShopHoliday.java lines 44–48 now use explicit LOCAL_TIME mappings. Opening intervals and staff windows are wall-clock values. Allocation.java lines 99–108 and 218–220 resolve local days and compare shifts in the salon's zone. V6 stores starts, finishes and release as timestamptz. Visits.jsx formats in Asia/Kolkata, including the explicit +05:30 input for rescheduling. V14 builds the inbox message in Asia/Kolkata. VisitNotifications.java selects upcoming instants relative to database now and uses the inbox message in email.

| JVM default | Headless Edge timezone | Fresh booking and reminder tests |
| --- | --- | --- |
| UTC | America/Los_Angeles | Passed |
| America/New_York | Asia/Kolkata | Passed |
| Asia/Kolkata | UTC | Passed |

Each pair used an Asia/Kolkata salon with 09:00–18:00 opening hours. The tests assert stored local times, seven copied shifts, 34 slots at 15-minute intervals for a 30-minute treatment and five-minute buffer. First slot 03:30Z = 09:00 IST, last 11:45Z = 17:15 IST. A confirmed appointment finished at 09:30 with release at 09:35 IST. The confirmation screen and each of three recipient messages agreed. No double conversion appeared. Separate reminder tests moved a disposable confirmed fixture into the one-hour window, ran the worker twice, compared both intended reminder messages to independently formatted instants, then verified cancellation invalidation. This exercises the reminder path without waiting an hour or delivering mail.

[Read-only historical hours query](phase-05-14-hours-review.sql) uses an explicit read-only transaction and timeout. Ran it only on disposable PostgreSQL 18.7. The empty schema returned zero candidates. Four synthetic CTE cases yielded the 03:30–12:30 row with a matching 09:00–18:00 weekly shift and an early opening with weak evidence. Normal matching hours and a UTC salon were excluded. This heuristic misses other offsets, matching-but-wrong shifts, special dates and midnight wraparound. It can flag legitimate early openings. Before any edits compare original records, salon confirmation, split intervals, holiday exceptions and affected reservations. No bulk correction, backfill or migration is authorized.

## Runtime and regression evidence

* Fresh local clone with no hardlinks, clean Git status before and after packaging. Only tracked source was used, with Java 21, existing Maven dependency cache, Docker Desktop and local base images. Offline clean package succeeded. Docker built with --no-cache, --pull=false and linux/amd64. Build output confirmed /app/app.jar: OK and copied the tracked metrics reader. The image runs as gullygroom. It depends on the local V5 runtime base and a Maven build stage, so a machine without those dependencies must provision them from a trusted source.
* Recommended local tag `gullygroom-backend:phase514-5a4287c`. Image ID `sha256:77e1294d95ce320a0ca209329446b9b16f3410fa8691497f8bb9f875d80fa938`. Packaged JAR SHA-256 `95245cbfd31734ac1cfdf9d442bfd0701be9ea9e780dfe9f17b37f5afbd518ac`. Local docker save archive 216378368 bytes. The exact checksum and location are in the deploy block below.
* Prod, two CPUs, 1024 MiB, nginx 9000 to Tomcat 8080, startup diagnostics enabled, no external network. Disposable PostgreSQL 18.7 and Redis 7.4.12. Hikari acquired a connection. Flyway validated and applied 15 migrations. PostgreSQL reported UTC, 15 successful rows and latest rank 15. V1–V15 have identical Git tree `c440b8c5aceff21ce54a6940f1dbbc6fa28f8d72` at b11e743, the reviewed tree and release. No V16.
* Spring Started in 22.35 s, process running 23.912 s, wrapper saw Tomcat at 24 s and readiness at 26 s. Sampled 320.7 MiB of 1 GiB, not a peak. Health, liveness, readiness, public shops and CSRF returned 200. Anonymous booking options, owner readiness, owner staff and visit history returned 401. POST slots, hold and refresh without CSRF returned 403. SIGTERM via docker stop completed in 6.36 s including client overhead. Spring reported graceful shutdown complete, Hikari closed, supervisor logged completion. Exit 143 follows the wrapper TERM trap. OOMKilled=false.
* Second prod instance used onboarding data from disposable PostgreSQL 17.12 with a separate Redis instance. Real owner and customer logins succeeded. Owner readiness passed and the customer received 403 on the same resource. Two eligible offers, one unavailable service, confirmed history, next slot 09:45 IST and a successful quote were verified against the built image. The full payment workflow ran in the test-profile browser journey with a mocked gateway. No capture was attempted from the production container.
* After confirmation, disabling staff bookability, deactivating the assignment, chair or service, adding a conflicting holiday and closing the week returned 409. Replacing the booked staff schedule with an empty one returned 422. Readiness remained intact. A stale hold after a barber was disabled returned 409. Another owner was denied details and assignment writes. The original role, payment, concurrency and notification regression coverage was retained.
* Maven offline verify passed 95/95 with zero skipped, failures or errors in 2 min 38 s, including desktop and mobile Edge and the fresh scenario. Nine Netty listener errors appeared during test container teardown, with no failed test or prod shutdown failure. Frontend Vitest 89/89 in eight files. ESLint zero errors, ten existing Fast Refresh warnings. Vite production build succeeded in 1.55 s using HTTP, /api/v1 and base /. The three matrix runs are repeats of tests included in the backend count.

## Remaining risks and release gates

Local success does not establish hosted AppSail startup, external network latency, real gateway performance or email delivery. India is the demonstrated customer timezone. The picker, reschedule input and notification text remain India-specific even though scheduling supports other salon zones. Structural readiness cannot guarantee bookable times after breaks, leave, special closures, fees or existing reservations. Schedule replacement can reject compatible edits when active appointments exist. Existing time data must be reviewed independently. No separate hosted data correction or provider test was performed. This audit does not authorize any deployment, data edits or external publication.

## Reproduce on Windows with PowerShell 7

Run from gg-booking with Docker Desktop running and a populated Maven cache. Use Java 21, Node 22, Edge, the frontend dependencies and the existing Playwright tooling. Docker also needs the local Maven stage, V5 base, PostgreSQL 17.12 Alpine, Redis 7.4.12 Alpine and node:22-bookworm-slim. No hosted credentials are required. The build below uses a different local verification tag so the accepted image is retained. Rebuilt byte hashes can vary with JAR and image timestamps.

~~~powershell
$root = (Get-Location).Path
$clean = Join-Path $env:TEMP ("gg514-clean-" + [guid]::NewGuid())
git clone --no-hardlinks --single-branch --branch feature/phase-05-booking . $clean
if ($LASTEXITCODE) { throw 'Clone failed' }
Push-Location "$clean/gullygroom_backend"
git checkout --detach 5a4287c1332233032e9c01f38a961d8c3c0700c1
if ($LASTEXITCODE -or (git status --porcelain)) { throw 'Check clean source' }
if ((docker image inspect gullygroom-backend:zoho-v5 --format '{{.Id}}') -ne 'sha256:df85f912e1a6c767a26b2f1fcaef7efe6f005ed27ff1b74b26534ed75f2d3f87') { throw 'Unexpected runtime base' }
.\mvnw.cmd -o -ntp -DskipTests clean package
if ($LASTEXITCODE) { throw 'Package failed' }
$sha = (Get-FileHash target/gullygroom-backend-0.1.0-SNAPSHOT.jar).Hash.ToLowerInvariant()
docker build --no-cache --pull=false --platform linux/amd64 -f Dockerfile.zoho --build-arg "APP_SHA256=$sha" -t gullygroom-backend:phase514-recheck .
if ($LASTEXITCODE) { throw 'Build failed' }
Pop-Location

$env:VITE_DATA_MODE='http'
$env:VITE_API_BASE_URL='/api/v1'
$env:VITE_BASE_PATH='/'
Push-Location "$root/gullygroom_frontend"
npm.cmd run build
if ($LASTEXITCODE) { throw 'Build failed' }
npm.cmd run test -- --maxWorkers=2
if ($LASTEXITCODE) { throw 'UI tests failed' }
npm.cmd run lint
if ($LASTEXITCODE) { throw 'Lint failed' }
Pop-Location

Push-Location "$root/gullygroom_backend"
$env:NODE_PATH="$env:TEMP/gg-phase04-tools/node_modules"
$env:GG_BROWSER='true'
foreach ($pair in 'UTC,America/Los_Angeles','America/New_York,Asia/Kolkata','Asia/Kolkata,UTC') {
  $j,$env:GG_BROWSER_ZONE=$pair.Split(',')
  $env:JAVA_TOOL_OPTIONS="-Duser.timezone=$j"
  $env:GG_ACCEPT_IMAGE=$null
  if ($j -eq 'Asia/Kolkata') {
    $env:GG_ACCEPT_IMAGE=docker image inspect gullygroom-backend:phase514-recheck --format '{{.Id}}'
    if ($LASTEXITCODE) { throw 'Recheck image missing' }
  }
  .\mvnw.cmd -o -ntp "-Dtest=OnboardingBrowserTest,OperationsTest#remindersFollowChanges" test
  if ($LASTEXITCODE) { throw 'Timezone or image check failed' }
}
$env:GG_ACCEPT_IMAGE=$null
$env:GG_BROWSER_ZONE='Asia/Kolkata'
.\mvnw.cmd -o -ntp verify
if ($LASTEXITCODE) { throw 'Regression failed' }
Pop-Location
~~~

## Deployment commands for later approval only

The archive is in the workstation's temporary directory outside Git. Preserve a reviewed copy before temporary storage expires. A rebuild or a new archive with a different checksum requires re-verification. No deployment command below was executed. Confirm the authenticated organization, existing staging project, environment and service names. Stop if prompted to create a new service or promote to production. Record the current backend archive and frontend release IDs and configuration before proceeding. If a known-good rollback pair cannot be identified, hold deployment.

Keep the existing AppSail custom Linux amd64 runtime, 1024 MB memory, 1024 MB disk, port 9000 and image entrypoint. Spring uses loopback 8080. Keep the approved prod secrets, HTTPS, CORS allowlist, secure cookies, CSRF, Redis auth, rate limits and Flyway. Keep bootstrap and demos off, use only test-mode gateway settings and prevent real email delivery. No new service variables are required. Review staging queues and startup timeouts before restart. The local empty-database check used GG_STARTUP_DIAGNOSTICS=true and GG_BIND_TIMEOUT_SECONDS=180. The populated image check used defaults. Do not infer a hosted timeout fix.

~~~powershell
$root=(Get-Location).Path
$archive=Join-Path $env:TEMP 'gg514-accept-5a4287c/gullygroom-phase514-5a4287c.tar'
if (!(Test-Path -LiteralPath $archive -PathType Leaf)) { throw 'Missing tested archive' }
if ((Get-FileHash -LiteralPath $archive).Hash -ne 'C01CAC7B83FC161988A39D2152A26734258F9D75F50C7A3EA26824B4FA544709') { throw 'Archive mismatch' }
$project=Read-Host 'Approved existing staging project ID'
$api=Read-Host 'Approved existing staging AppSail service'
$web=Read-Host 'Approved existing staging Slate site'
if (!$project -or !$api -or !$web) { throw 'Missing target' }
Set-Location "$root/gullygroom_backend"
catalyst.cmd deploy appsail --project $project --name $api --source "docker-archive://$archive" --port 9000
if ($LASTEXITCODE) { throw 'Stop before frontend' }
~~~

Follow a single instance through V15 validation, Tomcat start and readiness. Verify health and readiness 200, public shops 200, anonymous visits 401 and CSRF denial on an authorized smoke test. Stop on persistent 503, unexpected migrations, watchdog termination or repeated instance replacement. Check only approved staging data. Confirm the linked Slate revision actually contains the reviewed frontend, same-origin HTTP settings above and SPA fallback. If the build uses a remote Git source, a separately approved push is necessary before this step.

~~~powershell
Set-Location "$root/gullygroom_frontend"
catalyst.cmd deploy slate $web --project $project -m "GullyGroom Phase 05.14 acceptance 5a4287c"
if ($LASTEXITCODE) { throw 'Inspect Slate result' }
Set-Location $root
~~~

### Rollback after explicit approval

Restore the previously recorded Slate release first if the UI was updated. Restore the recorded compatible AppSail archive and prior environment. Do not assume a V5, V6 or V7 label means a known-good hosted release.

~~~powershell
$prior=Read-Host 'Absolute path to approved previous V15-compatible backend archive'
$expected=Read-Host 'Previously recorded SHA-256'
if (!$expected -or (Get-FileHash -LiteralPath $prior).Hash -ne $expected) { throw 'Rollback archive mismatch' }
Set-Location "$root/gullygroom_backend"
catalyst.cmd deploy appsail --project $project --name $api --source "docker-archive://$prior" --port 9000
if ($LASTEXITCODE) { throw 'Rollback failed' }
Set-Location $root
~~~

Repeat health, security and existing-appointment checks. Keep V15 and all booking, payment and notification data. A previous build may reintroduce the wall-clock issue. Suspend calendar edits until reviewed. Rollback does not repair historical times.
