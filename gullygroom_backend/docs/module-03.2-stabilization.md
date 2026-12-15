# GullyGroom Module 03.2 stabilization report

15 December 2026 | Baseline 6c7a157 | Local release candidate

## A. Executive summary

The frontend now handles partial HTTP workspaces, defers authentication until initialization completes, and preserves a server-issued draft ID through follow-up writes. Live checks were read-only and used the previously deployed site. Production acceptance remains open. No push, deploy, container rebuild, account creation, provider messages or database edits were performed.

## B. Root causes, evidence and regression coverage

Original line numbers refer to gullygroom_frontend/src at the baseline commit. The HTTP integration suite uses React with a simulated fetch transport.

| Issue | Evidence and cause | Change and regression coverage |
|---|---|---|
| A. Admin crash | features/workspace/admin.jsx 215 called s.audit.slice on a missing collection. lib/api/client.js 290-305 assembled only a partial workspace. Evaluating the expression with an absent audit property reproduced the reported TypeError. No deployed source map was required to reproduce the expression. | Initialize arrays, track unsupported capabilities separately and check audit before slicing. The HTTP admin render test supplies no audit and null page items. |
| B. Login 403 | lib/api/client.js 49-74 cached CSRF information without synchronizing it with the current browser cookie. SecurityConfig.java 61-85 and 191-206 use cookie-backed CSRF and accept the plain token header. An initial cookie race or stale header is plausible. The exact production login rejection remains unconfirmed. | Share readiness and CSRF acquisition, compare the cookie before reuse, omit stale bearer headers on public auth, invalidate cached metadata on session changes and unsafe 403. Tests cover missing and replaced tokens, login denial and no automatic replay. |
| C. Availability | lib/api/client.js 54 and 134 issued direct requests. The supplied nginx-zoho.conf converts upstream 502/504 to 503 with Retry-After 5. Live curl observed 503 and subsequent 200. That pattern is consistent with startup. It does not identify the cause of a registration failure. | One initial status check, then CSRF and session restoration. GET, HEAD and OPTIONS retry 502/503/504 up to six times within a 35-second request budget. Retry-After seconds or dates take precedence over backoff. The UI offers manual retry after failure. Tests cover recovery, exhaustion, cancellation and no login replay. |
| D. Duplicate drafts | features/workspace/owner.jsx 133-140 and 419-428 and lib/api/client.js 446 onward allowed another create after a partial operation. The historical triggers for IDs 1-3 are unknown. | UI and client guard concurrent creation. Capture the ID before address, hours and submit. Block repeat create after ambiguous errors and direct the owner to reload. Tests cover duplicate calls, timeout, failed address, versioned edit and submission. |
| E. Refresh | lib/api/client.js 75-111 put the shared promise inside the Web Lock, allowing queued calls to rotate sequentially. lib/api/hooks.js 16 invalidated every query from every subscriber. | Share one pending refresh outside the lock, compare the token sent by late requests, retry a safe request at most once after renewal, keep the session on temporary failure and treat anonymous refresh 401 as signed out. Tests exercise concurrency, role routing, logout and temporary failure. |
| Public and customer | lib/api/client.js 188 and 590 shared incompatible shop mappings. features/public/catalog.jsx 267 used demo distance. lib/utils.js 29 discarded slugs. features/workspace/customer.jsx 928 referenced undefined phone. | Separate public and private mapping, omit unsupported data and retain slug favorites. Discovery, detail, profile and favorite tests cover these paths. |

The resumed implementation also corrected a second normalization pass over owner shops that lost the version and address when hours arrived. A regression checks both fields after the hours request.

## C. File inventory

These paths are relative to gullygroom_frontend and include the earlier in-progress work.

| Files | Purpose |
|---|---|
| .env.example, src/config/brand.js | Default to same-origin HTTP. Only an explicit mock selection enables demo mode. |
| package.json, package-lock.json | Preserve Lightning CSS and pin package downloads. Restore missing Linux x64 glibc bindings for Tailwind and Rolldown. |
| public/_redirects | Include an SPA index fallback in dist. Verify host support before release. |
| src/App.jsx, src/lib/api/hooks.js | Set query freshness, remove redundant retries and subscriber invalidations, disable mutation retries. |
| src/lib/api/client.js | Transport, Problem Details, readiness, session state, models and lifecycle writes. |
| src/components/shared/shell.jsx, src/features/auth/auth.jsx | Session loading, retry handling and role guards. |
| src/features/public/home.jsx, src/features/public/catalog.jsx, src/lib/utils.js | HTTP discovery, locality, type, saved slug handling and detail fallbacks. |
| src/features/workspace/admin.jsx | Dashboard, server pages, direct detail lookup, status history and decisions. |
| src/features/workspace/owner.jsx | Draft editing, validation, submission, status, rejection feedback and duplicate protection. |
| src/features/workspace/customer.jsx | Profile and unavailable modules. |
| src/features/booking/wizard.jsx, src/features/workspace/appointment.jsx, src/features/workspace/staff.jsx | Guard unsupported live workflows. |
| vitest.config.js, src/test/auth-verification.test.jsx | Isolate demo tests and supply initialized verification state. |
| src/test/api-client.test.js, src/test/http-workspace.test.jsx | HTTP transport, render and command regression tests. |

This report is the only backend-directory file edited during this continuation. The Git inventory below also lists inherited deployment, startup, profiling and Catalyst files. They were left in place and are outside this frontend release. No deletions.

## D. Verification

- Windows Node 22.14.0 and npm 11.2.0. The initial install failed in the sandbox, then registry resolution failed for ws 8.23.2. Recovered exact tarball URLs and integrity values from the existing npm cache. An isolated offline clean install added 361 packages. A Linux x64 glibc dry run selected lightningcss 1.33.0, oxide 4.3.5 and Rolldown binding 1.2.1. Actual Slate installation and Linux build remain untested.
- npm.cmd test passed 71 of 71 across five files, zero failed and zero skipped. This includes simulated HTTP integration tests. npm.cmd run lint passed with ten Fast Refresh warnings and zero errors. npm.cmd run build passed. No Maven tests ran because this work required no backend source changes.
- Local dist contains /api/v1 and _redirects. A targeted scan found no localhost API URL, private key markers, database or Redis URLs, Brevo key prefix or AWS access key pattern. This scan cannot prove the absence of all possible secrets.

### Production assets

- admin-DLMtSJIf.js
- customer-cuX4UWWN.js
- gents_barbershop_1797057940778-Ci5JVdf_.jpg
- index-BJKLyrXq.js
- index-BxV47QEh.css
- ladies_beauty_lounge_1797057942545-CKXGpBHI.jpg
- layout-D-726nN8.js
- owner-Cd2_fQOk.js
- salon_hero_clean_1797057956751-BWm9BEcY.jpg
- unisex_hair_studio_1797057942573-g_TgflxD.jpg

## E. API compatibility

No server contract changes. Keep the current credentialed /api/v1 requests. Owner lists are arrays and admin lists are pages with items, page, size, totalElements, totalPages and hasNext. Private shops use numeric IDs, nested address, version, shopType, latestRejectionReason and status. The editor converts ISO weekday 7 to Sunday index 0 and sends the inverse on save. Public detail uses the slug. The public DTO omits status so visibility depends on the backend active-only query. Explicit non-active statuses are filtered defensively.

Owners create once, PATCH by numeric ID with version, PUT address and weekly hours as applicable, then POST submit. DRAFT and REJECTED can enter PENDING. Administrators approve to ACTIVE or reject with a reason. ACTIVE and PAUSED can be suspended. Restore uses ACTIVE. Server authorization and lifecycle checks remain authoritative.

## F. Security and live observations

- Access tokens remain in memory. Refresh uses the HttpOnly cookie and credentials include. CSRF metadata comes from GET /auth/csrf. The server-provided header accompanies unsafe requests. A generic 403 is never interpreted as proof of session expiry. No CORS, JWT, CSRF or role policy was relaxed.
- At https://gullygroom.anonymouschat.online curl received HTML 200 for / and /admin/dashboard. GET status, CSRF and public shops initially returned 503 and later JSON 200. The observed 503 included Retry-After 5, no-store and CF-Cache-Status DYNAMIC. The successful CSRF body token equaled the host-only XSRF-TOKEN cookie. No token values were printed. GET shops?page=0&size=1 returned page 0, size 1 and totalElements 0.
- Anonymous owner shops, users/me and paginated admin shops returned 401 application/problem+json. An earlier unpaginated admin call timed out. Python urllib received plain-text 403 even on public routes. This differs from the reported JSON login error. The Worker source was absent. Authenticated header forwarding, Origin checks, POST body forwarding, multiple Set-Cookie preservation, refresh cookie flags and rotation across real tabs remain unverified.

## G. Deployment impact

Release the frontend only after reviewing the release contents. No backend image, migration, Worker patch or new environment variable is required by these edits. Confirm Slate has the three values below. Avoid packaging local environment files, CLI state and unrelated startup experiments.

## H. Acceptance and remaining risks

The matrix distinguishes observations of the existing deployment from local checks of the candidate. BLOCKED indicates a missing deployed candidate, authorized test account, OTP access or appropriate salon fixture.

| # | Acceptance | Status | Evidence or remaining check |
|---|---|---|---|
| 1 | Site opens | PASS | Root returned HTML 200. Browser rendering of candidate pending. |
| 2 | Graceful cold start | BLOCKED | Observed recovery and tested client locally. Live UI pending. |
| 3 | Customer registration | NOT TESTED | No live account created. |
| 4 | Email OTP | NOT TESTED | No live email sent. |
| 5 | Customer login | BLOCKED | Local simulated login passed. |
| 6 | Owner registration | NOT TESTED | No live account created. |
| 7 | Owner login | BLOCKED | Local simulated login passed. |
| 8 | Admin login | BLOCKED | Local simulated login passed. |
| 9 | Admin dashboard | BLOCKED | Local render passed. HTML fallback alone cannot establish authenticated rendering. |
| 10 | Owner dashboard | BLOCKED | Local owner render passed. |
| 11 | Customer pages | BLOCKED | Local profile and discovery checks passed. |
| 12 | Existing drafts | BLOCKED | Server records require owner access. |
| 13 | Duplicate protection | BLOCKED | Local concurrency and timeout tests passed. |
| 14 | Draft edit | BLOCKED | Local PATCH version and PIN checked. |
| 15 | Submit | BLOCKED | Local submission order and invalid hours checked. |
| 16 | Review queue | BLOCKED | Requires pending fixture. |
| 17 | Approve or reject | BLOCKED | Local decision requests checked. No live decisions. |
| 18 | Active discovery | BLOCKED | Live public page was empty. |
| 19 | Private salon visibility | BLOCKED | Empty page and simulated filtering cannot establish every private state. |
| 20 | Reload | BLOCKED | Anonymous and authenticated refresh tested locally. |
| 21 | Logout | BLOCKED | Local session cleanup passed. |
| 22 | Unauthorized access | PASS | Live anonymous GETs denied on all three checked routes. Cross-account ownership remains untested. |
| 23 | Missing optional data | BLOCKED | Local admin and public render checks passed. |
| 24 | Unsupported features unavailable | BLOCKED | Local guards implemented. Live UI pending. |
| 25 | Production build | PASS | Windows Vite production build succeeded. |
| 26 | Secret exposure | NOT TESTED | Targeted local scan clean. Full deployed artifact review pending. |
| 27 | No HTTP mock fallback | BLOCKED | Local configuration and HTTP tests passed. Live candidate pending. |

The create guard protects one browser tab. It cannot guarantee idempotency after reload or across devices. Check existing drafts before repeating an uncertain create. No records were deleted. Web Locks serialize refresh where available. Real cross-tab login and logout races need browser testing. The editor supports whole-hour schedules and one break. Review more complex schedules before editing. Admin search and filters operate on the loaded server page. Favorites are browser-local and filter loaded public pages. Verify the exact live login 403 using sanitized correlation IDs, without recording tokens, passwords or OTPs.

## I. PowerShell release and rollback

From the repository root, run the following verification in a clean checkout containing the reviewed frontend. A cold registry install could still depend on registry availability.

~~~powershell
Push-Location .\gullygroom_frontend
$env:VITE_DATA_MODE = 'http'
$env:VITE_API_BASE_URL = '/api/v1'
$env:VITE_BASE_PATH = '/'
npm.cmd ci --include=optional
if ($LASTEXITCODE) { throw 'Install failed' }
npm.cmd test
if ($LASTEXITCODE) { throw 'Tests failed' }
npm.cmd run lint
if ($LASTEXITCODE) { throw 'Lint failed' }
npm.cmd run build
if ($LASTEXITCODE) { throw 'Build failed' }
Pop-Location
~~~

After release approval, from the root with the intended Catalyst project selected and authenticated, use the Slate-only subcommand. This command was not executed.

~~~powershell
catalyst.cmd deploy slate gullygroom-frontend
~~~

Confirm Slate serves dist, reload a deep link, compare the new asset names and repeat the acceptance matrix. If a regression occurs, redeploy the previously verified Slate release from its saved artifact or known-good source with its matching settings. Verify the old bundle and the same GET checks. No database rollback is needed.

## J. Git summary

Suggested commit message - Stabilize Module 03 HTTP sessions, salon lifecycle and workspace rendering

The worktree includes earlier unrelated backend edits. Review the frontend and this report separately. Git diff --stat excludes untracked files.

~~~text
git status --short
 M gullygroom_backend/Dockerfile
 M gullygroom_backend/README.md
 M gullygroom_backend/pom.xml
 M gullygroom_backend/src/main/java/com/gullygroom/GullyGroomApplication.java
 M gullygroom_frontend/.env.example
 M gullygroom_frontend/package.json
 M gullygroom_frontend/src/App.jsx
 M gullygroom_frontend/src/components/shared/shell.jsx
 M gullygroom_frontend/src/config/brand.js
 M gullygroom_frontend/src/features/auth/auth.jsx
 M gullygroom_frontend/src/features/booking/wizard.jsx
 M gullygroom_frontend/src/features/public/catalog.jsx
 M gullygroom_frontend/src/features/public/home.jsx
 M gullygroom_frontend/src/features/workspace/admin.jsx
 M gullygroom_frontend/src/features/workspace/appointment.jsx
 M gullygroom_frontend/src/features/workspace/customer.jsx
 M gullygroom_frontend/src/features/workspace/owner.jsx
 M gullygroom_frontend/src/features/workspace/staff.jsx
 M gullygroom_frontend/src/lib/api/client.js
 M gullygroom_frontend/src/lib/api/hooks.js
 M gullygroom_frontend/src/lib/utils.js
 M gullygroom_frontend/src/test/auth-verification.test.jsx
 M gullygroom_frontend/vitest.config.js
?? .catalystrc
?? catalyst.json
?? gullygroom_backend/Dockerfile.aot
?? gullygroom_backend/Dockerfile.aot-fast
?? gullygroom_backend/Dockerfile.zoho
?? gullygroom_backend/docs/module-03.2-stabilization.md
?? gullygroom_backend/nginx-zoho.conf
?? gullygroom_backend/pom.xml.backup
?? gullygroom_backend/start-zoho.sh
?? gullygroom_backend/startup-report.txt
?? gullygroom_backend/startup.jfr
?? gullygroom_frontend/.catalyst/
?? gullygroom_frontend/cli-config.json
?? gullygroom_frontend/package-lock.json
?? gullygroom_frontend/public/_redirects
?? gullygroom_frontend/src/test/api-client.test.js
?? gullygroom_frontend/src/test/http-workspace.test.jsx

git diff --stat
 gullygroom_backend/Dockerfile                      |   2 +-
 gullygroom_backend/README.md                       |  10 +-
 gullygroom_backend/pom.xml                         |  33 +
 .../java/com/gullygroom/GullyGroomApplication.java |  50 +-
 gullygroom_frontend/.env.example                   |   6 +-
 gullygroom_frontend/package.json                   |   3 +
 gullygroom_frontend/src/App.jsx                    |   3 +-
 .../src/components/shared/shell.jsx                |  18 +-
 gullygroom_frontend/src/config/brand.js            |   2 +-
 gullygroom_frontend/src/features/auth/auth.jsx     |  62 +-
 .../src/features/booking/wizard.jsx                |  22 +-
 .../src/features/public/catalog.jsx                | 162 ++++-
 gullygroom_frontend/src/features/public/home.jsx   | 211 +++---
 .../src/features/workspace/admin.jsx               | 797 +++++++++++++--------
 .../src/features/workspace/appointment.jsx         |  12 +-
 .../src/features/workspace/customer.jsx            |  92 ++-
 .../src/features/workspace/owner.jsx               | 377 ++++++++--
 .../src/features/workspace/staff.jsx               |  25 +-
 gullygroom_frontend/src/lib/api/client.js          | 702 ++++++++++++++----
 gullygroom_frontend/src/lib/api/hooks.js           |   8 +-
 gullygroom_frontend/src/lib/utils.js               |   4 +-
 .../src/test/auth-verification.test.jsx            |   1 +
 gullygroom_frontend/vitest.config.js               |   3 +
 23 files changed, 1929 insertions(+), 676 deletions(-)
~~~
