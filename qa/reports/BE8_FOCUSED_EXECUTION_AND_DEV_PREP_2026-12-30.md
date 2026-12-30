# BE.8 focused execution and Development preparation, 30 December 2026

## Local execution

Isolated worktree: detached `1f8e3c7725df9961a357cf94a763d6fcb7c4ebeb`. The original checkout and its local modifications were untouched. Windows reported 5.86 GB total RAM, 0.51 GB available at the initial check, and 62.78 GB free disk. Docker was initially unavailable; after the operator started it, Docker 29.9.3 exposed 2,833 MB to Testcontainers. Java 21 is available. The sandbox could not access the Maven cache or Docker pipe; approved elevated focused runs used both.

With `MAVEN_OPTS=-Xmx768m`, focused `BookingNotificationPolicyTest` (21/21) and `RazorpayActionContractTest` (1/1) passed, zero failures/skips. They validate current-role notification eligibility and provider request methods/payloads, but do not make backend API HTTP calls or assert database transitions. No production or hosted provider was contacted.

Added and executed `OperationsTest.staffMembershipAndInvitationHttpRejectWrongRolesWithoutChangingInvitations`: a seeded invitation, three authenticated MockMvc GET assertions (CUSTOMER memberships, CUSTOMER invitations, OWNER invitations each returned **403**), and unchanged invitation count. The final single-test run passed **1/1** on disposable PostgreSQL 17.12 at Flyway V59. Two earlier attempts failed due to test fixture mistakes: `shop` instead of `shop_id` in the assertion SQL, then using the class's `customer` field, which is actually a STAFF user. Both were corrected before the passing run; neither established an application authorization defect.

Four existing focused `OperationsTest` methods passed **4/4** together on disposable PostgreSQL V59: `refundReviewNoticeCannotClaimProviderCompletion`, `settlementDigestSeparatesCompletedAndProcessingAndDeduplicates`, `promotionalConsentDefaultsOffAndRejectsMassAssignment`, and `competingNotificationWorkersClaimOneDelivery`. They exercise service/database behavior and do not by themselves provide per-route authorized-write HTTP evidence. The remaining cross-customer/owner writes, broader DTO abuse, booking/payment transitions, fresh MFA and additional notification recovery remain pending. Existing handoff browser and integration evidence remains valid but does not fill the route matrix's `NOT_PROBED` fields. Generic 400/410/415 wrong-role responses remain inconclusive.

Next, selectively extend existing focused methods for tenant writes, MFA and financial idempotency with exact HTTP request/status and before/after DB assertions before changing a matrix cell. Reuse synthetic fixtures and mocked providers. Do not rerun all 734 tests by default.

## Read-only Development observations

The installed Catalyst CLI `project:list` confirmed project **gullygroom**, ID `75931000000070001`, active/base. This does not identify its AppSail or Slate releases. The documented Development AppSail `/api/v1/status` returned HTTP **503** three times, at **0.891, 0.146 and 0.150 seconds**. No release metadata was exposed. The documented customer Slate `https://gullygroom-frontend-ambthhjm.onslate.in/` returned 200 in 0.717 s; admin Slate `https://gullygroom-admin-dzbtlozh.onslate.in/` returned 200 in 0.590 s. Neither 200 identifies a deployed commit or build digest. Historical reports identify Neon project `lively-surf-17058201`, Development branch `phase05-staging` (`br-fancy-fire-aw8htf3l`), PostgreSQL 18, and a successful V50 at the December 25 checkpoint. **Current Neon identity, branch state and Flyway level are unverified.** The historical recovery branch `backup-before-phase07-20261225` (`br-floral-block-awi6z6ff`) is not evidence of a current restorable backup.

## V59 preflight and proposed commands — approval required before mutation

The existing `scripts/run-neon-dev-migrations.ps1` is pinned to V50 and must not be used. Before proposing a migration execution, the operator must independently confirm the current Neon project/branch, endpoint, database, PostgreSQL major version, and an isolated recoverable backup. Use the existing `Assert-NeonDevJdbcEndpoint` guard with the independently verified Development host/database. Supply credentials through process-scoped `FLYWAY_URL`, `FLYWAY_USER`, `FLYWAY_PASSWORD`; never print values or embed them in the URL. From `gullygroom_backend`, the **read-only proposed preflight** is:

```powershell
mvn -ntp flyway:info
mvn -ntp flyway:validate '-Dflyway.ignoreMigrationPatterns=*:pending'
```

Save and review the full `flyway:info` output. Require every applied migration to be Success with matching checksum, no Missing/Failed/Future/Outdated entry, and list each Pending version in numerical order through V59. Do not assume the current level is V50 or V58. Review SQL for every pending version and test the exact sequence on an isolated restore with the candidate backend before hosted approval. Take a protected encrypted dump and Neon restore point, record SHA-256, UTC cutoff, restore result, worker generation and provider event boundaries. Drain old workers and hold financial dispatch for cutover. Only after separate migration approval, the **proposed mutating command** is:

```powershell
mvn -ntp flyway:migrate '-Dflyway.target=59'
```

Then strictly validate, inspect actual history, readiness, route authorization, V59 promotional trigger behavior, booking/payment/notification invariants, and worker duplication. If the backend auto-runs Flyway on startup, align deployment order and maintenance so it cannot migrate unexpectedly. After V59, use a V59-compatible forward fix or separately proven rollback binary. Never edit old migration checksums or automatically restore over later writes; reconcile sessions, provider actions and storage objects.

## Three independent release artifacts

Candidate source is `1f8e3c7`; no JAR, image, archive, or frontend build digest was produced on this laptop. Build and hash each artifact on a capable host, verify its source SHA and environment, and record the currently deployed backend digest, both Slate revisions and configuration revisions before approval. The installed CLI supports distinct Development commands. **Proposed commands, not executed:**

```powershell
# Existing linked Development project, reviewed image archive and port only.
catalyst.cmd deploy appsail --project 75931000000070001 --name gullygroom-backend --source "docker-archive://<approved-archive>" --port 9000
# Run each from its correctly linked source directory after backend acceptance.
catalyst.cmd deploy slate gullygroom-frontend --project 75931000000070001 -m "BE8 customer 1f8e3c7"
catalyst.cmd deploy slate gullygroom-admin --project 75931000000070001 -m "BE8 admin 1f8e3c7"
```

Do not substitute the generic `catalyst deploy` script; it does not prove all three targets or their build identity. For both Slate apps, verify hosted build uses `VITE_DATA_MODE=http`, `VITE_API_BASE_URL=/api/v1`, `VITE_BASE_PATH=/`; admin also needs `VITE_ADMIN_APP=true`. Verify same-origin proxy routing, CSRF and cookies, actual CORS origins for both site origins, no wildcard credentials, SPA fallback and no secrets in Vite bundles. The backend needs the Development JDBC/SSL and Redis endpoints, `CORS_ALLOWED_ORIGINS`, JWT issuer/audience/keys, refresh and OTP secrets, invitation encryption, admin MFA/allowlist, trusted proxy and cookie flags, Razorpay Test Mode key/secret/webhook secret, email provider/key/sender, storage credentials and policy, worker and refund-dispatch flags, and metrics/alert settings. Inspect names/presence and revision only; do not print secret values. Pin previous independent AppSail and both Slate releases for rollback and verify schema compatibility before switching.

## Next approval boundary

No hosted migration, deployment, account mutation, provider transaction, Production access or merge occurred. To progress, obtain read-only Neon/Catalyst release metadata and a capable local Docker host, then complete the focused HTTP/DB cases. Migration, deployment, synthetic hosted accounts and Razorpay Test Mode transactions each require separate explicit approval against exact artifacts, backup evidence and rollback steps. All 60 outstanding entries and 32 production blockers remain open.
