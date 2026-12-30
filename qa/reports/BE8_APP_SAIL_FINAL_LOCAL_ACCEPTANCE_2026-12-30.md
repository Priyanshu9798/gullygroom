# BE.8 AppSail final local acceptance — 30 December 2026

## Decision

**Local image acceptance complete; Development deployment remains blocked.** The existing Linux amd64 image `gullygroom-backend:be8-v59` was not rebuilt. Its image ID remains `sha256:39e007979bdff5d48d8ff74887aa27980690292f0335945e79aa4eeb4a135c6b`. The saved `.release-be8/gullygroom-backend-be8-v59.tar` remains 194,969,088 bytes, SHA-256 `5FDAD0CCF30739256B8584034323E3F416CC32DD3AED910B5A3BDBDF9577F6C0`. Application source revision remains `8fe3b27125224346444462d017c78f1e152417a3`, JAR SHA-256 `1BAFA2DD0646E213CC2D2EBC5ED954691976E480FEC33FF52A477EF630BAFCD3`. Only the local image acceptance test fixture was corrected to generate disposable MFA and invitation encryption keys; neither JAR nor image changed.

## Executed focused evidence

| Execution | Passed | Failed | Skipped | Evidence boundary |
| --- | ---: | ---: | ---: | --- |
| `OnboardingBrowserTest` with `GG_ACCEPT_IMAGE` pinned to the image ID | 1 | 0 | 0 | Testcontainers PostgreSQL/Redis, mocked Razorpay, capture-only email, synthetic Customer/Owner/Staff/MFA Admin browser journey; nested production image login, owner readiness, customer denial, booking options/quote, revision and graceful shutdown. |
| `AuthIntegrationTest`, `AdminMfaSecurityTest`, `AdminMfaReplacementIntegrationTest`, `FinancialIncidentAdminControllerTest`, `BookingNotificationPolicyTest`, `RedisRateLimiterRecoveryTest` | 62 | 0 | 0 | Disposable source-level HTTP/integration and unit fixtures for cross-tenant denial, logout-all, refresh replay, MFA and replacement, financial incident controls, notification policy and Redis recovery. |
| `OperationsTest` with disposable loopback Redis | 182 | 0 | 0 | Disposable PostgreSQL, mocked provider and worker fixtures for staff invitation authorization, booking holds, duplicate payment verification, journal rollback, refund REVIEW/claim fencing, settlement reconciliation/digest and notification worker role rechecks/competing claims. |
| **Final focused runs total** | **245** | **0** | **0** | Previous 399/399 backend and frontend passing evidence retained; full suite not rerun. |

The nested production image check reported login, owner readiness, customer denial, two available and one unavailable offer, a confirmed visit, next-slot and quote checks; one sample was 337.2 MiB of 1 GiB and 0.96% CPU. It verified the image revision and exited `143 false` with supervisor completion and no forced shutdown. The separate stand-alone image test previously passed fresh Flyway V1–V59, JSON public routes, anonymous denial and clean shutdown. Authenticated Staff/Admin, MFA and financial mutation checks in this continuation ran in the disposable source-level fixtures, **not directly inside the production image**. These remain distinct evidence levels.

No real provider transaction occurred: the browser and Operations fixtures use a Mockito Razorpay gateway and capture-only email/media providers; the production image smoke used generated fixture secrets, disabled media/email/SMS delivery, no provider keys, and a local isolated Docker network. No hosted service or Neon connection was used.

### Failed attempts and confirmed fixture defects

1. The first onboarding attempt stopped before browser execution because `playwright-core` was absent in this worktree. It was installed locally without changing a lockfile.
2. The second attempt reached nested image acceptance but lacked the cached `node:22-bookworm-slim` client image. It was pulled locally.
3. The third attempt reached the nested image, which did not become ready because `image-acceptance.cjs` omitted production-required MFA and staff-invitation encryption keys. The test fixture now generates these keys in memory and passes them only to disposable containers. No application defect was found and no image rebuild was needed.
4. An isolated `OperationsTest` run had 178/182 passes and four 503 failures. All four persisted when rerun alone without Redis; logs identified `RedisConnectionFailureException` in the rate limiter. `OperationsTest` starts PostgreSQL but not Redis. A disposable Redis container on a random loopback port was supplied, and the complete class then passed 182/182. The failed attempts remain recorded; 503 was not treated as an authorization pass.

## Vulnerability scan

Socket-free Trivy scans used the saved archive as a read-only mount and wrote reports under ignored `.release-be8`. The OS scan found 0 critical, 0 high, 45 medium and 13 low Ubuntu 24.04 package findings in `.release-be8/scan/be8-v59-os-trivy.json`. The completed Java scan used the direct Java database source and a local cache; it detected 137 Java packages and **0 reported Java vulnerability findings** in `.release-be8/be8-v59-java-trivy.json`. These are point-in-time scanner results, not proof of future vulnerability absence. The earlier Java database transfer attempts did not produce reports and are superseded by the completed scan. The automatic approval review rejected an initial Docker-socket scanner proposal because it granted broad daemon control; the successful scan used no socket mount.

## AppSail Development deployment checklist — pending separate approval

1. Confirm Catalyst project `gullygroom` / `75931000000070001`, Development environment and exact AppSail service. Capture current image digest, startup/environment revision, health probe and previous restorable image. Keep Production out of scope.
2. Finish the already-approved **encrypted V50 Development backup and isolated PostgreSQL 18 restore rehearsal** on the capable laptop. Record SHA-256, restored V50 Flyway history/counts and restore duration. Preserve `phase05-staging/neondb` and historical branches.
3. Obtain separate approval to create empty `neondb_v59` in Neon project `lively-surf-17058201`, Development branch `phase05-staging` / `br-fancy-fire-aw8htf3l`, with confirmed owner/quota. Obtain later separate approval for Flyway V1–V59 migration and synthetic accounts. Historical V50→V59 data upgrade acceptance remains open.
4. Confirm the exact Development DB endpoint/branch and AppSail `DB_URL` target without printing credentials. Verify V59 successful history, JPA/schema validation, isolated Redis/session namespace, non-sending providers, financial/notification worker fencing, and Razorpay Test Mode configuration.
5. Establish an approved **atomic or otherwise safe image-plus-DB-target cutover**. The old V50 image must not start on V59 and this V59 image must not start on old V50. Record cutover time, previous image and settings, and post-cutover write reconciliation before any reverse switch. Preserve the working Cloudflare proxy and both custom domains without modification.
6. Verify the exact archive SHA-256 and image ID before AppSail import; deploy only after separate explicit approval. Check Java 21/non-root process, Nginx 9000, Tomcat loopback 8080, JSON status/readiness, health probe, cold-start recovery, authenticated four-role/MFA/tenant denial, session revocation, booking/payment idempotency, refund/settlement REVIEW behavior and notification workers with synthetic provider mocks/Test Mode as separately approved.
7. Capture hosted release revision, startup logs, resource samples and rollback artifact. Customer and Admin Slate are separate artifacts and deployment decisions; preserve their current releases unless independently approved. Do not infer their revision from this backend image.

**Remaining blockers:** encrypted Development restore proof, current AppSail image/config and rollback identity, Neon new-database owner/quota, safe cutover method, hosted worker/provider configuration, and separately approved hosted acceptance. The existing 60 open register entries and 32 production blockers remain open.
