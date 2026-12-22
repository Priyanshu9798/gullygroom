# Final image delivery correction | NO-GO for hosted deployment

Local starting HEAD b8d1839049f3f69db16a815f9e8164bacded1778, initially clean, 13 commits ahead of the local tracking ref origin/fix/phase-06-2-stabilization at 78f170e0d5e1570de013232ce4a6a0b9a0f9dde2. No remote refresh, external account access or deployment. Prior Phase 06.2 security work remains in place. This section supersedes earlier snapshots below.

**Confirmed locally** The previous Cloudinary signature input incorrectly included the URL version. The square crop parameter order differed from the official SDK. The editor dropped response headers and omitted the salon detail query when invalidating covers. The shared placeholder could block refreshed fallback URLs. The delivery default inherited upload admission. A decoder timeout, child crash and file rejection produced indistinguishable client errors. Each now has a correction and regression coverage.

**Unresolved hosted attribution** The supplied 401 path matches the da520b6 transformation generator. The current code does not generate it. A retained API response or older deployed artifacts remain possible. A specific cause for the hosted 422 was not reproduced. No private provider access, policy changes, deletions, cleanup retries, compute activation or paid actions were performed. No live JPEG/WebP acceptance claimed.

|Commit|Change|
|---|---|
|1b02841|SDK-compatible image and raw URL signing, official offline fixture generator and comparison|
|6d86420|Bounded fallback refresh, safe XHR response headers and diagnostic references|
|d8f80a2|Decoder outcomes, distinct 422 and 503 diagnostics, correlation and lifecycle verification|
|92f4e83|Configured delivery independent of upload admission, fail-closed metadata checks|
|11c19b3|Build identity in the image label, startup and frontend meta tag|
|848570e|Cover changes invalidate detail data, with a failing-then-passing regression|

Backend runtime 11c19b3b2c9ce761c4be3489f518e20756c377ed, frontend 848570ebea0ac4cab4561fd1649bdd58f6b2b888. No backend file differs between these revisions. All 170 backend tests passed across the main and gated runs. Final Vitest 147/147. Lint, production build and 14 media-browser cases passed. Local image index sha256:313309aa36c4ec1344aaec3502315f7c3a83d485ad838421dedb0ac47091a95b. No published digest. See [test evidence](phase-06-2/test-results.md), [identity and recovery](phase-06-2/deployment-runbook.md), [media contracts](phase-06-2/media-acceptance.md) and [deletion analysis](phase-06-2/database-audit.md).

**Release blockers** Require approved isolated provider credentials, live SDK-generated delivery checks and original access denial, visibility, replacement and cleanup evidence. Confirm hosted build identity, the finish response code with its safe correlation ID and the unresolved AppSail 503 windows. Reconcile pending deletion metadata before any separately authorized cleanup. Retain document storage off until verified scanner and private storage acceptance. Hosted phase05-staging remains reported V27. Local V28 already existed at the start. Do not start this binary against hosted V27 without approved backup, write coordination, migration and recovery verification. No schema change in this batch.

### Exact implementation and test files

~~~text
gullygroom_backend/Dockerfile.zoho
gullygroom_backend/src/main/java/com/gullygroom/common/exception/BusinessRuleException.java
gullygroom_backend/src/main/java/com/gullygroom/common/exception/ErrorCode.java
gullygroom_backend/src/main/java/com/gullygroom/common/exception/ServiceUnavailableException.java
gullygroom_backend/src/main/java/com/gullygroom/operations/CloudinaryMedia.java
gullygroom_backend/src/main/java/com/gullygroom/operations/MediaController.java
gullygroom_backend/src/main/java/com/gullygroom/operations/MediaLibrary.java
gullygroom_backend/src/main/java/com/gullygroom/operations/PhotoDecoder.java
gullygroom_backend/src/main/java/com/gullygroom/operations/PhotoIngestion.java
gullygroom_backend/src/test/browser/cloudinary-vectors.cjs
gullygroom_backend/src/test/browser/image-acceptance.cjs
gullygroom_backend/src/test/java/com/gullygroom/operations/CloudinaryMediaTest.java
gullygroom_backend/src/test/java/com/gullygroom/operations/OperationsTest.java
gullygroom_backend/src/test/java/com/gullygroom/operations/PhotoIngestionTest.java
gullygroom_backend/src/test/resources/media/cloudinary-vectors.json
gullygroom_backend/start-zoho.sh
gullygroom_frontend/src/components/shared/ui.jsx
gullygroom_frontend/src/features/media/MediaEditor.jsx
gullygroom_frontend/src/features/media/OptimizedImage.jsx
gullygroom_frontend/src/lib/api/client.js
gullygroom_frontend/src/test/media.test.jsx
gullygroom_frontend/src/test/stabilization.test.jsx
gullygroom_frontend/vite.config.js
~~~

Evidence edits are confined to this report and phase-06-2/{media-acceptance,database-audit,deployment-runbook,test-results}.md.

## Historical snapshots

# Phase 06.2 targeted corrections | BLOCKED

This review supersedes prior totals and release decisions below. Work began at 78f170e0d5e1570de013232ce4a6a0b9a0f9dde2, clean and tracking origin/fix/phase-06-2-stabilization, 12 commits and 28 changed files since da520b6. No new worktree or remote changes. The immutable local test image is tied to 1e7416c6838f7840801ab13f31942ab311e6a7b8. Tests-only commits 68c9c98, 5fa1135 and 550c0e6 follow it. Identify the evidence revision with git log -1 -- docs/phase-06-2-acceptance-report.md.

**Decision** Hold deployment. The main local regression and recovery gates passed. Live storage, document security acceptance, deployment-specific Worker review and hosted availability remain open.

|Finding and source|Cause and correction|Evidence and remaining limit|Commit|
|---|---|---|---|
|IMG-01 CloudinaryMedia.java 36, MediaLibrary.java 140, MediaEditor.jsx 92|The upload flag also controlled cleanup and reads. Split the capability gates with compatible defaults, guard claims and finalization and show disabled states.|All eight combinations, invalid config and interrupted replacement passed in CloudinaryMediaTest and OperationsTest. Changes to environment require drained replicas.|734d091, c87abba|
|IMG-02 CloudinaryMedia.java 66, 157|Provider policy may override intended access. Separate authenticated raw ciphertext from normalized image uploads. See [provider policy](phase-06-2/media-acceptance.md).|Production-only account. Presets, strict mode and two anonymous asset ownership mappings unresolved. No new provider access.|c87abba|
|IMG-03 ShopDocument.java 17, VerificationDocuments.java 32–178, DocumentVault.java 12, V28, VerificationDocuments.jsx 1|Previously metadata only. Added encrypted upload, quarantine, review permission, owner and admin UI, bounded download, replacement, audit and revocation.|HTTP authorization, CSRF, scanner cancellation, expiry and combined owner/reviewer browser journey passed with mocked storage and scanner. No live scanner, full PDF parser, live storage round trip or physical purge acceptance. Keep off.|c87abba, 8452c93, 5fa1135, 550c0e6|
|IMG-04 MediaLibrary.java 95, 313–360|Publication and cleanup are distinct. Existing directory filters and destruction queue retained. New test covers suspension, inactive and archived staff, service and salon withdrawal.|publicDirectoryRechecksVisibility passed along with existing review and replacement tests. Stable URLs already issued may survive withdrawal. No CDN purge proof.|68c9c98|
|IMG-05 CloudinaryMedia.java 78–122|BodyHandlers previously accumulated before checks. Stop before forwarding excess chunks, check MIME and enforce total deadline. 64 KiB JSON, 512000 B private images, 5000028 B ciphertext.|Loopback normal, oversized, wrong MIME, slow, interruption and connection failure passed. CloudinaryStagingAcceptance still uses test-only HTTP collectors, separate from runtime.|4798a5e, c87abba|
|IMG-06 MediaController.java 29, nginx-zoho.conf 30, PhotoIngestion.java 31|Body reads preceded child timeout. Added elapsed and declared-size checks, explicit proxy buffering and document body limits. Retained one decoder and child limits.|Simulated EOF mismatch, aborted and late input, oversized unknown-length reads, crash, timeout and recovery passed. Timer checks happen between reads. Nginx idle timeout is not a total client deadline. Direct stalled socket and real chunked abandonment remain untested.|4798a5e, 68c9c98|
|IMG-07 OptimizedImage.jsx 6–38, ShopDtos.java 256, client.js mapShop|Opaque signed strings previously needed parsing. Added delivery.webp, jpeg, dimensions and version alongside old sources. Legacy-only compatibility path remains.|Opaque fallback, replacement, missing WebP and stale events passed. Browser matrix passed.|08f958d, 1e7416c|
|IMG-08 CloudinaryMedia.java 198, MediaLibrary.java 20, shared/ui.jsx 21|c_limit can return fewer pixels than requested. Cap advertised widths, collapse duplicates and use smaller square crops. Accept covers under 640px.|60x90 and 720x1280 contract cases passed. Actual provider output sizes and private avatar resampling still need live acceptance.|08f958d, 68c9c98|
|IMG-09 DirectoryController.java 60, directory.jsx 62|Legacy PNG used a separate img tag. Routed through bounded component with lazy loading. See [reversible inventory plan](phase-06-2/database-audit.md).|Compatibility endpoint preserved. No hosted inventory, new thumbnail bytes or migration.|08f958d|
|IMG-10 edge-policy.mjs 1|Overbroad actuator rule and no timeout in supplied export. Prepared response, route, redirect and timeout helpers based on measured headers.|Four local tests passed. [Integration and upstream evidence](phase-06-2/hosted-validation.md). Full Worker composition and platform tests outstanding.|4331261|
|IMG-11 catalog.jsx 490, media-browser.mjs 71|Short loading placeholder displaced footer. Reserve space and prioritize first visible card. Six-image expansion retained.|[Measured lab comparison](phase-06-2/performance-report.md). No RUM or hosted traces.|1e7416c|
|IMG-12 CloudinaryStagingAcceptance.java 124|Staging approval alone did not check against production name. Require distinct environment, retain per-run ledger and compare decoded dimensions.|Exclusion test passed. Approved staging not provisioned. Replacement, live privacy and deletion proof outstanding.|68c9c98|
|IMG-13 image-acceptance.cjs 43, V28 line 1|V27 was hardcoded in recovery checks. Verified it separately then moved acceptance to V28. Added transaction-local plan fixture.|[PG18 restore](phase-06-2/rollback-runbook.md) and existing index plans passed. No current Neon branch verification.|c87abba, 68c9c98|
|IMG-14 ProductionEnvironmentValidatorTest.java 15|Prior patch review covered only a subset. Full reachable history scan plus runtime artifacts.|[One test placeholder](phase-06-2/security-audit.md), no confirmed live credential. No rotation or rewrite.|Evidence revision|
|IMG-15 PostgresIntegrationTest.java 83, OperationsTest.java reviewLegacyRestrictionUpgrade|Migration assertions expected V27. Added explicit V27 then V28 checks. Sequential build, tests and browser runs.|[Actual attempts and totals](phase-06-2/test-results.md), [local image ID and checksums](phase-06-2/deployment-runbook.md). No registry push.|c87abba, 1e7416c, 68c9c98|
|IMG-16 hosted-validation.md 1|Existing 503s lacked instance-level correlation. No speculative hosting or application tuning.|2048 MB retained. Missing AppSail logs and deployment identity. Hosted status unresolved.|Evidence revision|

## Historical reviews

# Phase 06.2 final blocker review | BLOCKED | NO-GO

Starting point f4e092938a79f80f03f1335cf32dd33f1643b422. Follow-up through 269aa4e changes verification tooling and tests only. No release promotion. Evidence links include affected files, limitations and follow-up steps. Earlier results below remain historical.

| Area | Previous status | Current status | Evidence | Remaining risk |
|---|---|---|---|---|
| Cloudinary ingestion security | Hosted flag enabled | Open | [967d447 media checks](phase-06-2/media-acceptance.md) | Live enforcement unverified |
| Synthetic asset cleanup | Incomplete | Local safeguards passed | 967d447 ledger and version checks | Earlier exact asset IDs missing |
| Real-provider image delivery | Pending | Blocked | Same media report | Staging credentials and scoped authorization needed |
| Private document delivery | Missing contract | Blocked | ShopDocument metadata only | Approve storage, access, retention and revocation |
| Zoho HTTP 503 | Intermittent | Reproduced | [Four 503 then four 200](phase-06-2/hosted-validation.md) | Instance logs and release identity missing |
| Performance | 25-user spike | Partial | [65b524c controlled runs](phase-06-2/performance-report.md) | One unexplained failure and CPU pressure |
| Role-wise browser testing | Partial | 30 routes at each width | [269aa4e browser matrix](phase-06-2/frontend-acceptance.md) | Combined login and action coverage open |
| V27 rollback | Pending | Local v10 smoke passed | [ed8de6e rehearsal](phase-06-2/rollback-runbook.md) | Limited workflow coverage |
| Database recovery | Pending | PG17 synthetic restore passed | Same runbook, 1970 ms | PG18 and independent backup unverified |
| Regression testing | Earlier pass | Incomplete | [Current attempts](phase-06-2/test-results.md) | Docker and browser failures, Vitest timeouts |
| Backend deployment | Held | Held | No new image published | Acceptance gates unresolved |
| Frontend deployment | Held | Held | Local build only | Coordinated release pending |

## Earlier acceptance snapshot

# GullyGroom Phase 06.2 | PARTIAL | NO-GO

Baseline da520b6538049383bd2bd2f7b08c62ea4c9287ba. Branch fix/phase-06-2-stabilization. Release source 48a712ab1eadac75568ec0b708c0d7d3f269fd6f. Subsequent report-only commit identifiable via git log -1 -- docs/phase-06-2-acceptance-report.md. No push, merge or deployment. No migration, booking, payment or provider configuration changes.

|Phase|Local evidence|Remaining acceptance|
|---|---|---|
|01|Production-profile image, isolated database migrations and recovery probes passed|Hosted 503 remains open|
|02|Authentication, JWT, rate limits and production Swagger checks passed|Full hosted auth and role matrix outstanding|
|03|Directory filters corrected in test, public metadata exclusion passed|Document storage and authorized delivery contract unverified|
|04|Operations and onboarding suites passed|Independent browser sweep of every receptionist and admin workflow incomplete|
|05|Single-slot contention, group and lifecycle regressions passed. Explicit signed image format and bounded fallback implemented|Real provider acceptance, cleanup and configuration pending|
|06|Review and retention regressions and frontend suite passed|Live deployment and recovery rehearsal outstanding|

No newly demonstrated P0 application defect. Open P1 provider and hosted availability gates preclude acceptance. The inventory and evidence matrix are risk based, not a line-by-line certification. All external acceptance and performance gaps remain explicit. No Phase 07 work.

- [Repository](phase-06-2/repository-audit.md), [traceability](phase-06-2/requirements-traceability.md), [defects and commits](phase-06-2/defect-register.md)
- [Security](phase-06-2/security-audit.md), [database](phase-06-2/database-audit.md), [booking](phase-06-2/booking-concurrency-report.md)
- [Media](phase-06-2/media-acceptance.md), [frontend](phase-06-2/frontend-acceptance.md), [performance](phase-06-2/performance-report.md), [tests](phase-06-2/test-results.md)
- [Deployment](phase-06-2/deployment-runbook.md), [recovery](phase-06-2/rollback-runbook.md), [hosted evidence](phase-06-2/hosted-validation.md), [worktree retention](phase-06-2/worktree-consolidation-plan.md)

Implementation history in order: 6f1736c audit, f18365a directory test, b9b559f explicit formats, ec0cf47 browser recovery, 4ae68e2 isolation and contention, 48a712a failure and load harness. Use git diff --name-status da520b6..HEAD for all paths. Runtime changes confined to CloudinaryMedia.java and OptimizedImage.jsx. Tests changed in CloudinaryMediaTest, CloudinaryStagingAcceptance, OperationsTest, phase06_smoke.py, media.test.jsx and media-browser.mjs.

146 backend plus 6 additional PostgreSQL cases and 142 frontend passed. Browser checks are not added again to this total. No live Cloudinary, hosted rollout or long-duration load acceptance. The prior deployment procedure assuming V18 must not be used.

## Hosted acceptance update — 2026-12-22

This update supersedes earlier hosted deployment and media delivery hold statements
for the specifically verified operations.

- Backend zoho-v11 deployed and responding.
- Hosted Neon Flyway V28 verified successfully.
- Latest frontend deployed to existing Zoho Slate application.
- Hosted WebP and JPEG delivery returned HTTP 200.
- New signed Cloudinary preset uses authenticated delivery and no anonymous access rule.
- Two new gallery uploads verified READY with matching Cloudinary metadata.
- Controlled image deletion returned HTTP 204.
- Neon transitioned to DELETED and Cloudinary asset absence was verified.
- Physical deletion completed asynchronously in approximately 160 seconds.

Remaining acceptance gates:
- Intermittent Zoho HTTP 503 root cause.
- Complete cross-role and cross-tenant authorization testing.
- Private document scanner and storage acceptance.
- Frontend dependency vulnerability review.
- Complete Phase 01-06.2 manual QA checklist.

Repository consolidation is not equivalent to production release certification.
Phase 07 remains on hold.

