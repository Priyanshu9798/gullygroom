# Targeted media regression | 2026-12-22 IST

Runtime source 1e7416c6838f7840801ab13f31942ab311e6a7b8. Tests-only additions 68c9c98. Earlier results below are historical. No build depended on external services.

| Evidence | Actual result |
|---|---|
| Initial targeted media and decoder | 8/8 then 10/10 after response and read checks |
| PG18 media, anonymous admission and concurrency | 12/12 including provider tests |
| PG18 document and vault tests | 8/8 including mock CLEAN, INFECTED, FAILED, UNAVAILABLE, replacement, revocation, cross-owner denial, default-denied ADMIN and cryptographic round trip |
| Initial Maven verify | 161 discovered, 5 migration count failures, 2 skipped. Tests still expected V27 as latest. |
| Corrected offline Maven verify with -Drc.pg18=true | 161 discovered, 159 passed, 0 failures/errors, 2 environment-gated browser suites skipped. Assertions now check V27 explicitly and one V28 upgrade. Includes 99 OperationsTest cases and 9 PostgresIntegrationTest cases. |
| GG_BROWSER=true BookingBrowserTest and OnboardingBrowserTest | 2/2 separately passed in 61.08 and 78.31 seconds. Isolated PG18.7, Redis, mocked services and final image smoke. |
| Additional targeted tests at 68c9c98 | 3/3. Decoder nonzero exit, actual ten-second timeout and recovery. Active, suspended, archived, inactive service and staff visibility. Production cloud exclusion. |
| Vitest with one worker | 144/144, 14 files. After encoding, formatting and loading corrections reran affected media and stabilization tests, 14/14. |
| ESLint and same-origin frontend | Initial lint failed on formatting and build failed on document UI encoding. Converted to UTF-8 and formatted touched files. Final lint exit 0, VITE_DATA_MODE=http VITE_API_BASE_URL=/api/v1 build 1.01s. |
| Browser media and edge | 7 cases each at 390 and 1366, plus two measured production-build traces. 4/4 Node policy tests. No live provider. |

Do not add targeted reruns to broad-suite totals. No full combined rerun after the tests-only commit. Gated role sweep and live Cloudinary test are separate from the two standard browser suites.

Reproduction from gullygroom_backend with disposable Testcontainers and protected production settings absent

~~~powershell
$env:MAVEN_OPTS='-Xmx192m -XX:ActiveProcessorCount=2 -XX:+UseSerialGC'
$env:MEDIA_INGESTION_ENABLED='false'
.\mvnw.cmd -o -ntp '-DargLine=-Xmx384m -XX:ActiveProcessorCount=2 -XX:+UseSerialGC' '-Drc.pg18=true' verify
$env:GG_BROWSER='true'
$env:GG_REHEARSE_RESTORE='true'
$env:GG_MEDIA_PLANS='true'
$env:GG_ACCEPT_IMAGE='sha256:5917088c1245a1e87346d4584452a379e086b6d72a3da19d68e1441673bf4c5a'
$env:NODE_PATH="$env:TEMP/gg-phase04-tools/node_modules"
.\mvnw.cmd -o -ntp '-DargLine=-Xmx384m -XX:ActiveProcessorCount=2 -XX:+UseSerialGC' '-Drc.pg18=true' '-Dtest=BookingBrowserTest,OnboardingBrowserTest' test
~~~

Run in a fresh shell. Use the existing Edge and playwright-core installation. Temporary logs in %TEMP%/gg06 include imgverify, imgfinal, imggaps, imgvitest, imgaffected, imglint3, imgbuild3 and imgafter. Do not publish raw logs.

## Previous results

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
