# Phase 05.15.14 — Integration acceptance

PR #4 targets feature/phase-05-booking from integration/phase-05-local. This review covers integration only. Production deployment, live payments and provider acceptance remain outside scope.

**205 local tests passed.** Clean-clone Maven verify at 4df9d06473b7f1e92377447b185ee5bc7e6ec13c passed 112 tests in 5 min 8 s, zero failures, errors or skips and zero Netty rejected listener notifications. Vitest passed all 93 tests, none skipped. Same-origin production build and ESLint passed. This supersedes two intermediate runs with one test incident each, described below. No hosted verification or provider approval is implied.

## Provenance and conflict decisions

| Ref | SHA |
|---|---|
| Common base | 423e7896b1928d40a95526c98992d51ab112c9dd |
| Original implementation, 14 unique commits | 3f76255c970aa85f090da6dc0146c946e3adb62c |
| Remote review fixes, 13 unique commits | 791a47937346abb2b5b8b1b0b203b9777763b22c |
| Runtime merge retaining both parents | 2885c29262c28e7f57224e45f96a3501a1cb1cab |

Local backups are backup/phase-05-before-sync-3f76255 and backup/phase-05-review-791a479. A separate gg-int worktree preserved the original worktrees, diagnostics and Catalyst files. The integration head after the runtime merge adds only acceptance tests and documentation. Use git diff --name-status 791a479 HEAD for the complete inventory.

* Dockerfile.zoho keeps APP_BASE override support and installs nginx only if absent. The default is the reviewed digest. Require a fresh, hash-verified JAR, non-root runtime, nginx template, observer, metrics.awk and supervisor. The base is a local dependency and still contains inherited layers. Provision that digest and inspect inherited layers before any release.
* App.jsx declares lazy Visits and Notifications once and keeps lazy wizard, confirmation and workspace routes. The owner chart remains split.
* owner.jsx combines useQuery with the readiness checklist and photo panels. The API client loads business hours only for an eligible selected salon in settings or approval. Failed reads offer retry. The dashboard avoids the previous fan-out. Guided owner-as-barber setup, business-hours copying, status separation and unavailable service explanations remain.
* Allocation calculates effective release including delays across midnight and reads staff windows in batches. ScheduleService retains date overrides and local wall clocks. Visits expires relevant customer or resource holds through their roots. VisitExpiry skips locked roots. RefundQueue preserves backoff, review escalation and the stable payment-based Razorpay idempotency key. All five reviewed service files match the remote head. No real provider calls were used.
* OperationsTest initially merged textually. The remote two-salon test called setup twice, causing an existing Mockito email answer to receive a null matcher before that test reached its lock. Separate fixture creation now leaves stubbing in BeforeEach. All lock, stale hold and notification assertions remain. HTTP workspace tests cover delayed and selected hours. No tests were removed.

## Migration evidence

The owner confirmed all persistent environments were at V15 or earlier before the rename. No hosted query was executed. No changes to V1–V15. V16__refund_queue_retry.sql depends on the existing V8 refund table. V17__managed_media.sql depends on users and shops, independently of refunds. Both retain exact Git blob contents from their respective parents, 1b6b8117f4fae8210752031bbd8b3b11a9f24f9e and 7d4af4786834a82d22476b7915096ba21fe7bfae.

Disposable PostgreSQL 17.12 databases applied 17 migrations from empty, two from V15 and one from refund V16. Each validated, re-migrated with zero pending scripts and queried both new structures. A separate PostgreSQL 18.7 prod startup applied all 17 in 0.968 seconds. Stop on any other V16 lineage. Never repair or overwrite history. See the deployment preflight and recovery procedure.

## Operational evidence

* A fresh local clone at the runtime SHA had clean status before and after offline Maven packaging and a no-cache linux/amd64 Docker build. App JAR SHA-256 484cff2b32a5be83466dcf7586e6df201307c645fd799eeb3e21e49b80884559. Local tag gullygroom-backend:phase515-integrated, image ID sha256:f9ece9189c5fe182ad8abb4bdb6dfe19360f9cdd76d0193b4947b25250aa649d, 592750046 bytes. The Windows temporary archive gg514int/phase515-integrated.tar has SHA-256 253870E5F8140346976202177BFF0933C62EEA1C2F37BE8773F58951BB9E5E32.
* Internal Docker network, isolated Postgres and password-protected Redis 7.4.12, generated credentials, no Cloudinary, two CPU limit, 1 GiB memory with swap disabled. Temurin 21.0.13.1, nginx 1.30.9, gullygroom user, observer.jar and metrics.awk present. Spring took 29.531 s, supervisor reported ready at 35 s. Tomcat loopback 8080, nginx 9000. Health, readiness and public shops returned 200, anonymous visits 401. Tomcat completed graceful shutdown, exit 143 and no OOM.
* Cgroup peak before decoder load was 397582336 bytes. Two sequential synthetic 5000×4000 PNG decodes executed inside the running application container returned 313627-byte JPEGs. Aggregate peak rose to 615178240 bytes (586.7 MiB), zero OOM events, 19 of 541 CPU periods throttled. These are single-container measurements. Native memory and CPU on AppSail may differ.
* A singleton semaphore rejects concurrent processing immediately. No decoder wait queue. The permit stays held through process exit even after forced termination. A local sleeping decoder test double timed out at 10120 ms with no surviving child 500 ms later. The child has a filtered environment, one active processor, 256 MiB heap, no ImageIO file caching. The nginx temporary request directory was empty at inspection. This does not establish an OS sandbox or a global fleet limit. Keep ingress body/time controls and monitor upstream traffic.
* At most 30 tickets per actor per hour by default, one claim per ticket, two outbound uploads per process. The stricter existing 5000000-byte cap is below 5 MiB. Retain 20 MP and 6000 px limits. Static JPEG, PNG and WebP normalize to fresh JPEG. Animation, non-image input and remote sources are rejected. Server-only signatures, no-store owner-only avatars, tenant checks and durable deletion retries remain. Secret-pattern checks of the diff found no embedded credential indicators. Keep debug payload logging disabled. No real credentials, sensitive delivery links or live transactions were used.
* On a minimal disposable PostgreSQL fixture the actual VisitExpiry SQL skipped a locked overdue PAY row, expired another overdue REQUESTED row within a 500 ms lock timeout and preserved a confirmed visit. The next sweep collected the released row. The application tests separately exercise cross-salon isolation and refund retries.

## Regression record

The first integrated run exposed the two-salon setup error above. The next run passed all 58 operations tests but revealed an unrelated flaky assertion. A valid UUID contained the literal hex sequence "bad". The security test now checks the complete UUIDv4 shape of the replacement header for an input containing CRLF. No filter behavior was changed. Commit 4df9d06473b7f1e92377447b185ee5bc7e6ec13c contains only these regression test changes and the contention case.

The browser fixture exercised registration, OTP, approval, incomplete configuration, owner-only setup, copied shifts, assignment and second barber, mobile checklist, tenant and reserved-resource protections, customer selection through mocked capture and three inboxes. It also exercised owner gallery reordering, staff profile and portfolio and private avatar. During concurrent synthetic gallery finishes using mock storage and a real decoder, one succeeded and one returned busy. Slot search completed in 253 ms, 228 ms and 127 ms across three runs. These single requests do not characterize sustained load.

The separate production-image check on disposable populated data verified login, owner readiness, customer denial, two offers, one unavailable service, confirmed visit, 09:45 IST next slot and quote. No real Cloudinary or Razorpay access. The unit and integration suites cover overlapping requests, group rollback, cancellation, rescheduling, refunds, reminders, timezone, authorization and media lifecycle. The live Cloudinary acceptance class is explicitly outside the regression suite.

### Reproduce locally

Use Java 21, Docker Desktop, Node and Edge. Build the production frontend per the combined guide, keep the same dist beside the backend, install playwright-core 1.66.0 in an isolated tools directory and point NODE_PATH at its node_modules. Run the following in PowerShell at the integration checkout root, with no hosted service credentials. Use the exact tested image or explicitly record the rebuilt ID.

~~~powershell
$root=(Get-Location).Path
Set-Location "$root/gullygroom_frontend"
npm.cmd run lint
npm.cmd run test -- --maxWorkers=2
Set-Location "$root/gullygroom_backend"
$env:GG_BROWSER='true'
$env:GG_BROWSER_ZONE='UTC'
$env:JAVA_TOOL_OPTIONS='-Duser.timezone=Asia/Kolkata'
$env:MEDIA_INGESTION_ENABLED='false'
$env:GG_ACCEPT_IMAGE=docker image inspect gullygroom-backend:phase515-integrated --format '{{.Id}}'
if (!$env:GG_ACCEPT_IMAGE) { throw 'Missing integrated image' }
.\mvnw.cmd -o -ntp verify
Set-Location $root
~~~

## Frontend

Production HTTP build uses /api/v1, base / and same-origin routing. ESLint passed after restoring LF in the two conflicting JSX files. Vitest passed 93 tests in nine files. Local Lighthouse used the same three-run Edge mobile harness, mocked API and blocked external fonts as the earlier baseline.

| Metric | Previous | Integrated |
|---|---:|---:|
| Median performance | 91 | 91 |
| Median LCP | 2742 ms | 2715 ms |
| CLS | 0 | 0 |
| Initial image bytes | 43110 | 43110 |
| Total initial bytes | 277718 | 277861 |

Scores 88, 93 and 91. LCP 2710, 2777 and 2715 ms. Nine requests each, one 1024 px hero, 197985 JS bytes transferred. The 2500 ms LCP target remains open. No hosted performance claim.

## Release gates

Keep MEDIA_INGESTION_ENABLED=false. Provider security checks still need protected credentials and independent permission. Use the [combined deployment and rollback guide](phase-05-14-15-combined-deployment.md), [provider settings](phase-05-15-provider-setup.md) and [security acceptance](phase-05-15-13-cloudinary-acceptance.md). Restore a compatible previous application or forward-fix while retaining V16 and V17. Confirm database recovery, historical hours, sandbox payments and hosted resource headroom before deployment. No deployment or automatic merge is authorized.
