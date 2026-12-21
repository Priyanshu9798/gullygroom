# Phase 06 local test evidence

Baseline 32439ea, application b3820e1, smoke runner e907bf8. Windows, Docker Desktop 29.9.3, local disposable services only. Test counts overlap across runs.

|Run|Result|Elapsed|
|---|---|---|
|Baseline Maven offline verify|124 passed|7m19s|
|Baseline Vitest|120 passed in 11 files|22.08s|
|Baseline frontend lint and build|passed|build 1.64s|
|Final Maven clean verify|131 passed, zero failures, errors or skips|4m53s|
|Final targeted PG18|16 passed, zero failures, errors or skips|1m21s|
|Final Vitest|137 passed in 14 files|30.64s|
|Final ESLint and build|zero errors or warnings, build passed|build 1.56s|

Run from gullygroom_frontend first, then gullygroom_backend. Adjust NODE_PATH to a local playwright-core installation with Edge available. Use clean local environments without provider credentials.

~~~powershell
npm.cmd ci --prefer-offline --no-audit --no-fund
npm.cmd run build
npm.cmd run test -- --maxWorkers=2
npm.cmd run lint
Set-Location ../gullygroom_backend
$env:NODE_PATH="$env:TEMP/gg-phase04-tools/node_modules"
$env:GG_BROWSER='true'
$env:GG_BROWSER_ZONE='UTC'
$env:JAVA_TOOL_OPTIONS='-Duser.timezone=Asia/Kolkata'
$env:MEDIA_INGESTION_ENABLED='false'
.\mvnw.cmd -o -ntp '-Drc.pg18=true' '-Dtest=OperationsTest#review*+favourites*,PostgresIntegrationTest' test
.\mvnw.cmd -o -ntp clean verify
python -u src/test/phase06_smoke.py
~~~

The main run includes 75 OperationsTest cases and nine PostgresIntegrationTest cases on PostgreSQL 17.12 with Redis 7.4.12 available. The second database version ran seven selected operations tests and nine integration tests. Both exercised fresh migration, populated upgrade through V18 to V24, preserved policy data and repeat migration. No hosted snapshot was used.

BookingBrowserTest passed in 51.01s. Desktop and narrow viewport coverage at 1366 and 390 pixels included existing booking controls. The role journey covered customer and linked barber attestations, both reviews, a fresh repeat slot up to Hold & continue, saved targets after reload, reminder preference changes, public and personal scores, owner reply surviving edit, seven-day analytics, reporting without automatic removal, admin hiding, public removal, appeal acceptance and separate restoration. See browser test assertions for exact viewport coverage.

OnboardingBrowserTest passed in 65.15s. Fresh registration, local verification, Papermind configuration, approval and customer mocked checkout continued to both confirmations, ratings, saved items and repeat quote. A fixture advanced attendance via real owner actions at a controlled clock. No second charge or real payment. No physical-device certification.

Earlier iterations corrected line endings, async UI waits and save state, duplicate browser fixture setup and SQL alias syntax. An interrupted run had no result. An interim 127-pass run predates four additional tests. Final counts above supersede those attempts.

## Docker evidence

The first internal-only network did not expose the requested loopback port. The committed harness uses a disposable bridge, publishes only the application on loopback and generates local keys. The bridge permits egress. No live provider credentials were supplied.

- Dockerfile.zoho linux/amd64, production profile, two CPUs and 1 GiB, PostgreSQL 18.7 and Redis 7.4.12
- gullygroom-backend:phase06-129106f193ff
- Local image ID sha256:cd34cd255502863fda539ab217b2ab8ad17612b87302deaf08d69717d058e3f0
- Verified JAR label 129106f193ff05af0f626d58895d7a5c5655571cda1ff75d68895262ad00b5d9
- Readiness 200 after 14.22s, 24 successful migrations. Directory, ranked directory and demo reviews returned 200. Review queue, favourites and reputation returned 401 anonymously.
- One post-sampling observation of 318.3 MiB and 0.67% CPU. Peak usage unknown. Docker stop returned container status 143, OOMKilled false. This establishes termination without proving in-flight request draining.
- Harness exited zero. See performance report for query samples. Browser tests ran separately against the test application.
