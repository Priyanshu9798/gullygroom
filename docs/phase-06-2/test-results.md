## Final frontend verification | 848570e

147 of 147 tests passed across 14 files with one Vitest worker. ESLint and Vite same-origin production build passed. Edge media-browser passed seven controlled outcomes at both 390 and 1366 px. With 400 ms fixture delay the 390 px run recorded 924 ms LCP, 0.000125 layout shift and 186192 image bytes. At 1366 px it recorded 620 ms, zero shift and 372384 bytes. Neither trace showed duplicates or unexpected errors. Synthetic lab responses do not establish provider behavior or user percentiles. Gitleaks returned zero findings on the runtime/test patch range b8d1839..848570e and final dist. Logs relred, relgreen, relfinalui, relfinallint, relfinalbuild and relfinalbrowser are local only.

# Final delivery baseline and targeted checks

Starting state b8d1839049f3f69db16a815f9e8164bacded1778. Existing results were read before the explicitly requested new baseline. New tests were added only after the baseline.

|Stage|Evidence|
|---|---|
|Before changes|Offline Maven verify with PG18.7 discovered 166, 164 passed, 2 environment-gated browser skips, zero errors/failures. Includes 102 operations, 7 Cloudinary and 6 ingestion tests. Vitest 144/144. Existing Edge media-browser harness 7/7 scenarios at each width.|
|Before changes, packaged decoder|Previous image 5917088c1245, network none. Synthetic GPS JPEG, PNG and WebP yielded normalized JPEG 633, 633 and 634 bytes. Animated WebP rejected with old exit 2. No reproduction of a valid-file 422.|
|SDK comparison|Cached official Node SDK 2.9.0, analytics off and dummy configuration. Six URL fixtures regenerated offline with exact comparison. CloudinaryMediaTest 8/8, then 9/9 including delivery defaults and rejection of anonymous access rules.|
|Upload and rendering|Media frontend unit tests 8/8 with legacy fallback-only refresh and empty-body correlation headers. Targeted backend 17/17 across provider, decoder, provider verification and HTTP diagnostic paths. Includes actual decoder subprocess failures, mocked HTTP rejection and local loopback transport.|
|Corrected Maven verify|11c19b3. 170 discovered, 168 passed, 0 failures or errors, 2 gated browser skips. Includes 103 operations cases, 9 provider and 7 decoder tests. Browser results are accounted separately.|
|Initial frontend verification|11c19b3. 146/146 across 14 files. Lint, same-origin build and media-browser passed. Mobile 390 DPR2, CLS 0.000125 and LCP 996 ms. Desktop 1366, CLS 0 and LCP 648 ms. Local production bundle with synthetic API records and 400 ms delay. No live CDN measurements.|

Both separately gated suites passed on PostgreSQL 18.7. BookingBrowserTest took 61.74 s and OnboardingBrowserTest took 83.13 s. The latter included the private document UI (mocked storage and scanning), fresh synthetic registration, payment fixtures, six media types, booking protections and a restored V28 image smoke. Across Maven and the separate browser runs all 170 backend tests executed successfully. The clean V28 fixture restore and digest comparison took 1976 ms. Image smoke elapsed 13780 ms, one sample 339 MiB of 1 GiB and 0.97% CPU. Exit 143, OOM false, supervisor completed, no forced termination. Startup revision and image label both matched 11c19b3b2c9ce761c4be3489f518e20756c377ed. The packaged JAR matched Maven SHA256. Network-isolated decoder CLI in the final image emitted normalized JPEGs of 633, 633 and 634 bytes from JPEG, PNG and WebP fixtures. Animated WebP returned the specific exit 11.

The focused salon detail invalidation test first failed on 11c19b3 with isInvalidated false. It passed after the cover-specific correction in 848570e along with all nine stabilization tests. This last edit only affects frontend code and tests. The combined backend onboarding run used the earlier frontend. No claim of a live-provider or hosted browser pass.

Non-additive results. Local transient logs in %TEMP%/gg06 use relbase, relui0, relbrowser0, relsdk, relcodes, relcap, relverify, relui, rellint, relbuild, relbrowse, reldocker and relaccept. No hosted data or production payment, provider or email requests were required.

## Previous checks

## Document acceptance addendum | 2026-12-22 IST

Only test sources changed after the local runtime build. Two new OperationsTest cases and the expanded OnboardingBrowserTest passed against disposable PostgreSQL 18.7. Do not count this browser rerun as a new suite.

- 5fa1135, OperationsTest.java 1970 and 2012. First attempt had one pass and one failure. The single-request JWT test helper skipped CSRF, confirmed by inspecting Spring Security Test 7.2 bytecode. The corrected test installs a test authentication principal and leaves CsrfFilter in place. The protected POST without a token returned 403. The same request with a valid test CSRF token succeeded. Verified anonymous 401, default-denied admin, unrelated account denial, permitted download headers and bytes, reject, reviewer grant removal, revocation and denied retrieval. The timeout test observed cancellation after the eight-second deadline, FAILED scan, subsequent CLEAN scan and expiry denial before a storage read. Targeted recheck passed. No authentication policy changed.
- 550c0e6, onboarding.cjs 12 and 240, OnboardingBrowserTest.java 54–75, reputation.cjs 13. Optional browser acceptance sets GG_DOCUMENT_UI=true. The initial document UI steps passed but subsequent customer login timed out. No failure response status was captured. Reused the synthetic administrator session through its browser request context instead of performing an additional password login. The added response assertion now checks the later review login before navigation. No rate-limit changes or added waits. Final expanded browser test passed 1/1, zero failures, errors or skips in 80.32 s. No Docker acceptance flags were set for this targeted run.
- The owner submitted a synthetic PNG through the dashboard. An explicitly designated administrator downloaded byte-identical content and approved it. The owner refreshed, replaced and revoked it. Asserted SUBMITTED, SCAN_CLEAN, DOWNLOAD, APPROVED, SUBMITTED, SCAN_CLEAN, REPLACED and REVOKED in order. Storage was an in-memory map confined to the fixture and malware results were mocked. Testcontainers disposed of database state. No live object, real scanning or provider deletion was exercised.

Reproduce from the backend in a fresh shell with playwright-core on NODE_PATH, GG_BROWSER=true and GG_DOCUMENT_UI=true. Run the same Maven memory settings below with -Drc.pg18=true and -Dtest=OnboardingBrowserTest. Logs imghttp, imghttp2, imgdocui and imgdocui2 are local only. Keep failure dumps private.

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
