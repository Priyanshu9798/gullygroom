# Phase 05.15 test protocol

> Historical 626920a behavior. [05.15.13](phase-05-15-13-cloudinary-acceptance.md) supersedes the browser grant, upload protocol, provider controls and deployment gates below. Do not enable the old direct upload path.


For current results see the [integration report](phase-05-15-14-integration-report.md). Use isolated Docker Desktop, Java 21, Node, Edge and an out-of-tree playwright-core 1.66.0 installation. Clear inherited provider and production settings. Build the frontend first per the [combined plan](phase-05-14-15-combined-deployment.md). Do not point this suite at hosted infrastructure.

~~~powershell
$root=(Get-Location).Path
$tools=Join-Path $env:TEMP 'gg-phase04-tools'
npm.cmd install --prefix $tools playwright-core@1.66.0
$env:NODE_PATH="$tools/node_modules"
Set-Location "$root/gullygroom_frontend"
npm.cmd run lint
npm.cmd run test -- --maxWorkers=2
Set-Location "$root/gullygroom_backend"
$env:GG_BROWSER='true'
$env:GG_BROWSER_ZONE='UTC'
$env:JAVA_TOOL_OPTIONS='-Duser.timezone=Asia/Kolkata'
$env:GG_ACCEPT_IMAGE=docker image inspect gullygroom-backend:phase515-integrated --format '{{.Id}}'
if (!$env:GG_ACCEPT_IMAGE) { throw 'Missing production image' }
.\mvnw.cmd -o -ntp verify
~~~

## Historical results at 626920a

Maven verify passed 101 tests with zero failures, errors or skips in 2 min 59 s. The final log contained zero rejectedExecution or listener submission failures. Vitest passed 92 tests in nine files. ESLint completed without warnings and the same-origin production build passed. Together these cover the original 184 plus nine new cases.

## Scope and evidence

* Testcontainers supplies disposable PostgreSQL and Redis. Browser fixtures use PostgreSQL 17.12 and Redis 7.4.12. Existing 95 backend tests and 89 frontend tests remain. Six additional backend cases cover grant structure and redaction, gallery isolation, replacement with outage and retry, malformed and expired objects, role-specific ownership, private profile, archive cleanup, quotas and rate limiting. Three additional frontend cases cover invalid input, responsive rendering and cancellation/retry with simulated XHR.
* Edge exercises fresh OTP registration, approval, incomplete configuration, owner shifts and assignments, second barber, service and chair setup, customer checkout, mocked capture, three recipient inboxes and reserved-resource protection. It intercepts upload requests to uploads.invalid and uses mocked inspection. Mobile owner cover and gallery, multiple files and reordering, desktop barber profile and portfolio and private customer avatar are exercised. The production image check reuses the disposable populated fixture with separate Redis. It verified login, owner readiness, cross-role denial, two offers, one unavailable service, confirmed visit, next slot 09:45 IST and quote.
* In the first full run two new assertions compared private owner DTOs to the redacted public response. Tests now independently expect zero for salon-level public targets while verifying all remaining fields. The production code did not change for this correction.
* The prior acceptance log had nine Netty listener submission failures during Redis handshake/reconnection after executor termination. Spring cached clients could outlive class-scoped Redis containers. Stop Lettuce in AfterAll before Testcontainers teardown and close each affected context. No log filter or reduced level. Ten focused tests passed with zero matching messages. This supports a test lifecycle race, without proving every historical occurrence had the same cause.
* Fresh empty database smoke used the clean-built amd64 image on a Docker internal network, PostgreSQL 18.7, Redis 7.4.12, prod, 1024 MiB, 2 CPUs, generated throwaway JWT and service secrets, no external access, dummy provider settings, startup diagnostics enabled and 180-second timeout. Flyway applied all 16 migrations in 3.108 s. Initial 503 transitioned to UP. Spring reported 45.092 s startup (46.838 s process age) under concurrent local load. Health, readiness, liveness, shops and CSRF returned 200. Anonymous private reads returned 401 and unprotected POST attempts returned 403. Docker stop with a 42-second allowance logged graceful shutdown and pool closure, exit 143 and OOMKilled=false. Removed the temporary app, database, Redis and network.
* No real uploads, provider metadata stripping, native device camera selection, live CORS, CDN purge, real payment, hosted instance or provider billing behavior was tested. An isolated network proves startup tolerates provider unreachability. It cannot establish hosted latency or provider compliance.
