# Phase 05 — Local acceptance record

Baseline 6179b8e6e65d0f84b53e164b72690791be88aebc. The original audit recorded 112 backend and 93 frontend tests. This run used a separate Windows worktree, Java 21, local Docker Desktop, disposable PostgreSQL 17.12 and Redis 7.4.12 and synthetic users. Provider storage and payment capture were mocked. The external media ingestion flag remained false.

| Check | Observed result |
|---|---|
| Maven offline verify | BUILD SUCCESS in 6 min 36 s. 118 passed across 17 suites, zero failures, errors or skips. Includes 62 operations, 7 authentication, 9 PostgreSQL and two browser tests |
| Vitest | 119 passed in 11 files, 21.65 s. Original 5 s test timeout. Total unique backend plus frontend tests 237 |
| ESLint and same-origin Vite production build | Both exit 0. Build reported 1.39 s |
| Flyway | Fresh and upgrades starting at V15, V16 and V17 through V18 on disposable databases. Validation and second no-op migrate passed. Git diff contains only V18 in migration directory |
| Logging | Login canary absent from captured output. Full verify log count zero for canary UUIDs, Bearer JWT prefix and sensitive fields in RegisterRequest, LoginRequest, VerifyEmailRequest, TokenResponse, IssuedTokens, ResetPasswordRequest and AcceptStaffInvitationRequest. No rejected listener submissions found |
| Browser | UTC browser, Asia/Kolkata JVM. Desktop 1366 and mobile 390 booking checks. Fresh registration, email verification, admin approval, missing configuration, owner-only setup, shift copy, second barber, policy saves through both editors with reload, mocked checkout, confirmed reservation, three inboxes, protected edits and account lookup, status and session tests passed |
| Media | Mock storage. Owner cover and gallery, reorder, 360 px gallery replacement after reload, 430 px service photo and persistence after reload, desktop staff photo and portfolio, mobile private avatar. Full-collection component tests for gallery and portfolio passed. A focused repeat verified mobile reload and deletion for all six types plus portfolio replacement |
| Supplemental browser fixture | Local intercepted Edge at 390 px. Holiday POST, PATCH and DELETE included revision checks on updates and deletes. Page width 390. Future walk-in hid check-in and proposal. Processed refund showed no contradictory review text. This fixture exercised rendering using synthetic HTTP responses |
| Production profile | Fresh linux/amd64 Dockerfile.zoho image on internal network, two CPUs and 1 GiB. Readiness, login, owner report, cross-role denial, mixed offers, confirmed visit, 09:45 IST next slot and quote passed |
| Resource and shutdown sample | Smoke runner took 36,950 ms including readiness polling and API checks. One post-smoke sample of 322 MiB / 1 GiB and 0.81% CPU. Supervisor completed shutdown, exit 143 after TERM, OOMKilled false, no grace-expiry message. A second run completed the smoke sequence in 18,280 ms with a 320.1 MiB and 1.19% CPU sample. Both shutdown checks passed. No peak measurement or hosted performance claim |

Local tag **gullygroom-backend:phase05-stabilization**. Local manifest list digest **sha256:84ac53e7dd3d6d3481505d50bd03a694569d56b26fe6b235c951cc674bf86197**. Backend runtime inputs match 59ec454. The initial browser run preceded a frontend-only expired-cancel guard. A focused onboarding rerun used the final UI. The guard did not change the backend image.

An additional focused rerun of OperationsTest#reconcilesPolicyOnlyWithOwnerRevision passed after strengthening the test. Two synchronized submissions of one policy revision produced one success. Assertions also cover a stale retry, another identity, rejecting out-of-window quotes and reserving a seven-minute floor against a five-minute service buffer. This extends one of the 118 tests and is not counted twice.

## Reproduction in PowerShell

Use a clean disposable development environment with no hosted credentials, the pre-cached pinned Docker bases, Maven dependencies, Testcontainers dependencies, node:22-bookworm-slim, Edge and playwright-core available. The browser harness reads the built frontend dist directory. Keep logs private. The checksum is computed from the packaged artifact. Subsequent Maven builds can change archive timestamps.

~~~powershell
$env:MEDIA_INGESTION_ENABLED='false'
Set-Location gullygroom_frontend
npm.cmd ci --prefer-offline --no-audit --no-fund
npm.cmd run test -- --maxWorkers=2
npm.cmd run lint
npm.cmd run build
Set-Location ../gullygroom_backend
.\mvnw.cmd -o -ntp package -DskipTests
if ($LASTEXITCODE) { throw 'Packaging failed' }
$hash=(Get-FileHash target/gullygroom-backend-*.jar).Hash.ToLower()
docker build --network=none --build-arg "APP_SHA256=$hash" -f Dockerfile.zoho -t gullygroom-backend:phase05-stabilization .
if ($LASTEXITCODE) { throw 'Image build failed' }
$env:GG_ACCEPT_IMAGE=(docker image inspect gullygroom-backend:phase05-stabilization --format '{{.Id}}')
if (!$env:GG_ACCEPT_IMAGE) { throw 'Missing local image' }
$env:NODE_PATH="$env:TEMP/gg-phase04-tools/node_modules"
$env:GG_BROWSER='true'
$env:GG_BROWSER_ZONE='UTC'
$env:JAVA_TOOL_OPTIONS='-Duser.timezone=Asia/Kolkata'
.\mvnw.cmd -o -ntp verify
~~~

## Retest history and limits

Docker Desktop initially had no engine pipe. After local restart the operations suite passed. An initial Docker build rejected a missing JAR checksum. The verified builds used the required digest. Early frontend runs encountered line-ending lint errors, a menu effect assertion race and a 5 s owner dashboard timeout during concurrent backend work. Edited files were formatted, the assertion now awaits the menu request and the final full frontend run passed without increasing the timeout. Raw logs stay outside Git.

The suite covers selected scenarios and fixtures. No real provider acceptance, remote migration, staging load test, registry upload or deployment was performed. See the [resolution matrix](phase-05-defect-resolution-matrix.md) for residual gaps.
