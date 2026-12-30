# BE.8 Development release preflight — 30 December 2026

## Decision: BLOCKED

Candidate source is local checkpoint `603e08f` plus the focused changes on this isolated verification branch. No hosted state was changed. The original checkout was untouched. The operator supplied read-only Neon history: PostgreSQL **18.7**, database **neondb**, Flyway **V1–V50 all successful**. This is operator evidence, not a fresh database query from this laptop. Candidate migration checksum comparison, current project/branch/endpoint identity and recoverable backup proof remain pending. The deployed backend's startup Flyway validation of V1–V50 is evidence for its own artifact only.

## Focused frontend change and evidence

Customer and admin clients now retry rejected network fetches only for GET/HEAD/OPTIONS, using the existing six-retry cap and one 35-second request deadline. Session revision changes abort active reads and prevent stale workspace, CSRF or access-token results after login/logout. An exhausted read leaves the existing manual Retry path. POST/PUT/PATCH/DELETE requests are not availability retried; payment verification, booking, refund and settlement writes must retain authoritative status and idempotency checks before any manual repeat.

Sequential low-memory Vitest runs: customer `cold-start-recovery.test.js` **6/6** and existing `http-workspace.test.jsx` **24/24**; admin `cold-start-recovery.test.js` **6/6** and existing `http-workspace.test.jsx` **28/28**. Cases cover 503→200, network error→200, seven 503 attempts then manual recovery, logout/account change during retry, and a financial POST sent once on 503. These are mocked client tests, not hosted acceptance. Full suites were not rerun.

## Readiness source review

`start-zoho.sh` starts Nginx on AppSail port 9000 before Java/Tomcat binds 8080. `nginx-zoho.conf` maps upstream 502/504 to 503 with `Retry-After: 5`; the supplied 269-record log summary found 24 sampled 503s before Tomcat and none after startup. The source's optional bind deadline defaults to disabled. `application-prod.yml` defines readiness from `readinessState,db,redis` and liveness from `livenessState`. The Catalyst probe path, startup grace, threshold and deployed config are still unknown. A listening Nginx socket is not readiness. No source or hosted setting was changed for this review.

## Guarded V50→V59 sequence

1. Independently match Neon Development **project ID, branch ID, endpoint host, database neondb and PostgreSQL 18.7** to the intended Catalyst Development backend. Record a redacted connection identity; stop on any mismatch. Do not use the V50-pinned `scripts/run-neon-dev-migrations.ps1`.
2. With read-only credentials, save `flyway_schema_history` (version, description, type, checksum, installed rank, success) and candidate `flyway:info`. Run `flyway:validate` against the exact candidate files, allowing pending versions only. Stop on failed, missing, future, out-of-order or checksum mismatches. Do not repair checksums.
3. Confirm pending order exactly: V51 admin MFA replacement; V52 booking notification current roles; V53 promotional preferences; V54 promotional campaign outbox; V55 staff invitation OTP; V56 staff invitation email outbox; V57 financial booking notices; V58 financial incidents and delivery review; V59 promotional publication trigger fix. Reconcile each script with the actual info output before migration.
4. Capture a current Neon restore point and encrypted logical backup with SHA-256, timestamp, retention and tested access. Restore to an **isolated** Development clone; prove DB identity and V50 history there. Rehearse V51→V59 and candidate backend startup on the clone, then test MFA, invitation, booking, payment/refund/settlement transitions, promotional trigger and notification outbox/worker recovery. Record elapsed time and restore result. Do not expose customer or financial rows.
5. Review worker generation, scheduled jobs, financial dispatch and provider event boundaries. Define a short cutover that drains old workers and holds outbound financial dispatch until candidate compatibility is verified. Prevent old/new workers from claiming the same outbox records. Confirm whether backend startup runs Flyway automatically so deployment cannot trigger an unapproved migration.
6. Only after separate explicit migration approval: recheck target and backup evidence, run the reviewed V51→V59 migration on Development, validate history/checksums, and run read-only readiness and focused acceptance. Stop and investigate on any mismatch. Recovery uses the proven restore or a schema-compatible forward fix after reconciling external effects; never restore blindly over later writes.

Run Flyway from `gullygroom_backend` with process-scoped `FLYWAY_URL`, `FLYWAY_USER` and `FLYWAY_PASSWORD` set from the authorized Development credential source. Keep values out of command output. After endpoint/database guard verification, the proposed **read-only** commands are:

```powershell
mvn -ntp flyway:info
mvn -ntp flyway:validate '-Dflyway.ignoreMigrationPatterns=*:pending'
```

The proposed **mutating** command, requiring separate approval after the isolated rehearsal, is `mvn -ntp flyway:migrate '-Dflyway.target=59'`. Immediately follow it with strict `mvn -ntp flyway:validate` and `mvn -ntp flyway:info`. Do not infer approval from this document.

## Three independent release and rollback checklists

**Backend AppSail `gullygroom-backend`:** record current deployed revision/image digest, prior deployable image, exact new archive digest/source SHA, Java/runtime/config revision, Development JDBC/Redis identity, CORS and cookie/CSRF origin policy, JWT/OTP/MFA secrets by *name/presence only*, Razorpay Test Mode/email/storage configuration, worker/dispatch flags and actual health probe. Verify candidate startup on V59 clone; gate traffic on readiness UP; test authentication, tenant denial, financial idempotency and notification recovery. Roll back only to an image proven compatible with V59, or apply a reviewed forward fix. Do not use an old V50-only artifact against V59.

**Customer Slate `gullygroom-frontend`:** record current site/revision/asset digest and prior deployable revision. Build from pinned source with `VITE_DATA_MODE=http`, `VITE_API_BASE_URL=/api/v1`, `VITE_BASE_PATH=/`; verify same-origin proxy to Development AppSail, CORS/CSRF/cookies, no embedded secrets, cold-start and logout recovery. Deploy independently only after backend acceptance. Roll back to the recorded compatible Slate revision and verify its API contract.

**Admin Slate `gullygroom-admin`:** separately record site/revision/asset digest and prior deployable revision. Verify the same API/base settings plus `VITE_ADMIN_APP=true`, admin access boundary, MFA and session behavior. Deploy independently after backend acceptance; roll back this site independently to its recorded compatible revision.

## One consolidated console evidence request

Please supply **only still missing** redacted console evidence: (1) Catalyst Development AppSail current and previous release IDs/digests, status, probe path/grace/threshold and worker/financial-dispatch configuration state; (2) current Neon project ID, Development branch ID, endpoint host, candidate checksum comparison, current backup/restore point metadata and isolated restore result; (3) customer and admin Slate site IDs, deployed and previous revisions, build settings names, proxy target and backend connectivity. Do not send credentials or data rows. The supplied PostgreSQL 18.7, neondb and successful V1–V50 history need not be resent.

Hosted migration, deployment, configuration changes, account mutations, provider transactions, push and merge each remain outside this preflight. All 60 outstanding register entries and 32 production blockers remain open.
