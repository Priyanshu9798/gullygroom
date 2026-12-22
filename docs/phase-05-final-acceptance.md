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

## Phase 05.17.1 — Final rerun

**240 unique tests passed.** Maven verify passed 120 tests with zero failures, errors or skips in 4 min 27 s on PostgreSQL 17.12 and disposable Redis. Vitest passed 120 in 11 files. Lint and the same-origin production build exited successfully. The initial expanded Maven run had one failed browser fixture described below. The subsequent full rerun passed with both browser tests enabled.

The production-profile check ran the local image identified below by immutable ID on the isolated network. It verified readiness, login, readiness details, cross-role denial, mixed offers, a confirmed appointment, the next IST slot and a quote. Smoke elapsed was **18,367 ms**. The post-smoke sample was **331.3 MiB / 1 GiB and 0.76% CPU**. The supervisor completed shutdown with status 143, OOMKilled false and no forced kill. The elapsed measurement includes polling and API calls. It is not JVM startup time. Resource readings are single samples.

The browser used final dist at 1366 and 390 px with additional 360 and 430 px media checks. It verified real holiday CRUD, protected reservation and policy conflicts, cross-tenant refusal, an advanced client clock with HTTP 409 on early check-in, all six replacement flows with mocked storage, the legacy dashboard failure, account controls and the onboarding journey. No staging infrastructure was involved.

## Phase 05.17.1 — Image provenance

Verification tests in c099b4d3953348eac5f0119a604cde38a5edd6f0. No runtime changes from be76764e220da1056b9d7a23d49317397d872221.

Reviewed be76764e220da1056b9d7a23d49317397d872221 against backend revision 59ec45480d537e1142334017a00caba5bf126410. No diff in src/main, pom.xml, Dockerfile.zoho, StartupDiagnostics.java, start-zoho.sh, diagnostics/metrics.awk or nginx-zoho.conf. The final frontend runtime is f511eaa02d8965caf1c16b7c8cfa2027a6dbc4c3. The frontend is built separately.

Both historical runs used the same final linux/amd64 local artifact. The run logs record smoke outcomes and samples. They do not independently print the immutable digest. Attribution uses the build export, original invocation and retained local image inspection. Do not confuse the earlier superseded image beginning 669e0944 with either run below.

| Historical log | Local Docker ID and index digest | Smoke elapsed | Memory sample | CPU sample | Shutdown |
|---|---|---:|---|---|---|
| verify6 | sha256:84ac53e7dd3d6d3481505d50bd03a694569d56b26fe6b235c951cc674bf86197 | 36,950 ms | 322 MiB / 1 GiB | 0.81% | 143, supervisor complete, no forced kill or OOM |
| browser9 | sha256:84ac53e7dd3d6d3481505d50bd03a694569d56b26fe6b235c951cc674bf86197 | 18,280 ms | 320.1 MiB / 1 GiB | 1.19% | 143, supervisor complete, no forced kill or OOM |

- BuildKit platform manifest sha256:961630ddb7bf7897ff39731b98ab7b3332663fc1eec1fc2c97bdd46d7a2c4c84
- Config sha256:a3ac0f35543f1c702920c521d9ef046c163be70e9827047d5a3a3b3f80c55903
- Extracted /app/app.jar SHA-256 4436099aaca75f0c3dfc907d90e5c44d6b4f1e3964cc16ccc28034bcf2fae1d2

A stopped, network-isolated container supplied the actual files. All 522 non-directory JAR entries matched the local packaged artifact by path and SHA-256. The supervisor, metrics and proxy configuration matched after the Dockerfile's CRLF normalization. This comparison verifies local artifacts and tracked inputs. It does not assert a bit-reproducible rebuild or registry availability.

### Test count reconciliation

| Revision | Backend | Frontend | Unique cases |
|---|---:|---:|---:|
| f511eaa02d8965caf1c16b7c8cfa2027a6dbc4c3 | 118 | 118 | 236 |
| be76764e220da1056b9d7a23d49317397d872221 | 118 | 119 | 237 |
| c099b4d3953348eac5f0119a604cde38a5edd6f0 | 120 | 120 | 240 |

The earlier 236 was an intermediate subtotal. Commit 96a84709ae02a965be6e7dbc99a7cd34375baa83 strengthened an existing policy test. Commit 516b7fc99d8a272b9ede136958edc0a1df23615e added the frontend identity-switch and elapsed-draft case. Its browser assertions extended an existing backend test. The report commit added no tests. The release review independently reran the original 119 frontend cases before adding a storage-denial case. The candidate UI production build completed in 1.27 s. The expanded 120-case frontend suite passed in 34.52 s, with lint exit 0.

The RC tests add two backend methods for clock boundaries and administrator races. Populated upgrades, legacy compatibility, media assertions and real holiday requests extend existing methods. The PostgreSQL 18.7 run passed 73/73 (64 operations and nine PostgreSQL cases). Do not add these repeats to unique totals. The full browser stack runs with PostgreSQL 17.12. PostgreSQL 18 coverage is limited to the two server suites.

To run the old frontend check, export gullygroom_frontend from 6179b8e with git archive to an isolated directory. Run npm.cmd ci --offline --no-audit --no-fund and npm.cmd run build inside the exported frontend. Set RC_LEGACY_DIST to the absolute path of that trusted local dist before Maven verification. The main browser flow continues to use the final candidate dist. Repeat the PostgreSQL 18 check from gullygroom_backend with the following command.

~~~powershell
.\mvnw.cmd -o -ntp test "-Drc.pg18=true" "-Dtest=PostgresIntegrationTest,OperationsTest"
~~~

The first RC browser pass rejected a synthetic policy PUT with HTTP 400 before reaching reservation validation. The harness had copied the read DTO without the reconciliation boolean. The corrected test separately checks the missing field and sends the complete write DTO to exercise reservation protection.
