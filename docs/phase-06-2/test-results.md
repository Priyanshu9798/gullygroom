## 2026-12-21 follow-up | BLOCKED

The earlier totals below apply to the earlier revision. Do not sum overlapping attempts. Local logs under %TEMP%/gg06 are transient.

- 62finalall, offline clean verify with GG_BROWSER and GG_ROLE_SWEEP enabled. Six suites completed with 25 passes and zero skips. BookingBrowserTest timed out navigating to /shops/gg05-demo-1 at 12 seconds. The stalled test JVM was stopped under severe host memory pressure. No complete Maven result.
- 62limited, PostgreSQL 18 restore and anonymous media denial retry. Onboarding fixture hit NoClassDefFoundError for MediaProvider. Testcontainers stalled creating Ryuk for OperationsTest and the test process was stopped. Both checks remain open. Last docker ps still listed synthetic containers 6a59ea99dfff, e6221016486a and 52fcb73a4dff. Confirm Docker health and test ownership before cleanup or retry.
- Clean compilation succeeded. In-process Maven run 62package had two PhotoIngestionTest errors. Normal forked offline Maven package with -Dtest=CloudinaryMediaTest,PhotoIngestionTest passed 7/7 with no skips or errors (62fork). The execution-mode difference remains unexplained. No replacement release image certified.
- Vitest with two workers passed 141/142. Owner routing exceeded 5 seconds. One retry encountered allocation failure. Single worker passed 139/142. Routing alone passed 8/9 then 9/9 with --testTimeout=15000 and identical assertions. No green full rerun. ESLint log contains no findings. Same-origin production build completed in 4.54s, index.html SHA256 e29bb39d0cf7d3c8cc7cd492fd6923fc876340380b57a22d56e52d36e4d29ad7.
- 269aa4e browser scripts passed node --check. See frontend-acceptance.md for partial role coverage. Retry on a healthy Docker host with adequate free memory, first the two blocked tests, then combined browser and complete regression before promotion.

# Verification log

From gullygroom_frontend with the existing unchanged lockfile installation, Node 22.24.0 and same-origin production settings:

~~~powershell
npm.cmd test
npm.cmd run lint
$env:VITE_DATA_MODE='http'
$env:VITE_API_BASE_URL='/api/v1'
$env:VITE_BASE_PATH='/'
npm.cmd run build
$env:NODE_PATH="$env:TEMP/gg-phase04-tools/node_modules"
$env:GG_BROWSER_CHANNEL='chrome'
node media-browser.mjs
~~~

142 passed, 14 files, no skips. Lint exit zero including the new harness. Build passed, no hits in dist scan for private key marker, database URL and selected backend secret names. No claim of exhaustive secret detection. Vite harness setup initially failed module loading and used invalid trailing-comma mock URLs. Corrected the imports and mock fixtures before the 14 Chrome passes.

From gullygroom_backend with local Docker Desktop:

~~~powershell
$env:MEDIA_INGESTION_ENABLED='false'
$env:NODE_PATH="$env:TEMP/gg-phase04-tools/node_modules"
$env:GG_BROWSER='true'
$env:GG_BROWSER_ZONE='UTC'
$env:JAVA_TOOL_OPTIONS='-Duser.timezone=Asia/Kolkata'
.\mvnw.cmd -o -ntp clean verify
.\mvnw.cmd -o -ntp '-Drc.pg18=true' '-Dtest=OperationsTest#singleSlotContention+verificationMetadataIsNotMedia' test
$env:GG_LOCAL_LOAD='true'
$env:GG_LOCAL_FAILURES='true'
python -u src/test/phase06_smoke.py
~~~

First Maven attempt reported 41 tests, 8 Docker initialization errors, zero assertion failures. Started Docker Desktop and verified engine 29.9.3. Clean retry 146/146 in 6m29s with zero failures, errors or skips. Includes 90 operations cases, 10 authentication/JWT, 9 PostgreSQL, 1 Redis, 1 production Swagger, 2 browser and 33 other cases. BookingBrowserTest 71.04s and OnboardingBrowserTest 88.65s. Six additional test cases added after compilation passed separately on PostgreSQL 18.7. Total distinct green cases 152 backend plus 142 frontend. Earlier five focused signing/ingestion passes overlap the full run. Provider staging acceptance is outside default discovery and was not executed. No live payment or notification provider verification.

Production smoke passed three public 200s and five protected 401s, all 27 migrations, packaged checksum, 315 read requests, two dependency interruptions and graceful stop. See [performance](performance-report.md). No claim of every role/browser permutation.
