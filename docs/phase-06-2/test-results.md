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
