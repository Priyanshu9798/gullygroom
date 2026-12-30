# BE.8 fresh V59 Development plan — 30 December 2026

## Decision and evidence boundary

**BLOCKED for database creation and release.** The operator approved only a protected encrypted export of Development `phase05-staging/neondb` and isolated local PostgreSQL 18 restore rehearsal. This laptop had 0.52–0.68 GiB free RAM and lacked `age` and a PostgreSQL 18 Docker image, so the export and restore were not run. The guarded procedure is prepared in `scripts/rehearse-neon-v50-encrypted-restore.sh`; see `BE8_ENCRYPTED_RESTORE_REHEARSAL_2026-12-30.md`. Preserve Development `phase05-staging/neondb` at V50 through cutover and rollback review. Do not touch the separate Production default branch or delete historical branches. Historical V50→V59 upgrade acceptance remains **unverified** even if a fresh V59 database passes.

Operator console evidence identifies Neon project `gullygroom` / `lively-surf-17058201`, selected Development branch `phase05-staging` / `br-fancy-fire-aw8htf3l`, PostgreSQL 18.7, `neondb`, and successful Flyway V1–V50. Nine of ten branch slots are occupied and historical backup branches are visible. The operator supplied endpoint host `ep-floral-mode-awc37nom.c-12.us-east-1.aws.neon.tech`; matching it to the selected branch and AppSail configuration, plus the restore window and account quota, remains unverified. The current role reports CREATEDB and the new name is free. Read-only aggregate counts were queried: ADMIN 2, CUSTOMER 7, OWNER 2, shops 1, visits 9, payment attempts 2, refunds 0, settlement items 0, media assets 24, private documents 0, staff invitations 1, refresh sessions 191. The operator attested that all existing Development records are synthetic or explicitly disposable; provider-mode and external-effect reconciliation remain pending. No deletion is approved.

The supplied Slate panels show **empty environment variable lists**, with customer React + Vite, CLI source, root `./`, output `dist`, `npm install`, `npm run build`, Node 22. No new deployed revision is inferred. Direct `.onslate.in` preview URLs return SPA HTML for `/api/v1/*`; the operator-supplied custom Development domains `gullygroom.anonymouschat.online` and `admin-gullygroom.anonymouschat.online` use the existing `gullygroom-proxy` and returned JSON 200 for `/api/v1/status` after one cold-start wait, and problem+json 401 for unauthenticated `/api/v1/admin/monitoring`. These custom domains are the supported release entry points. No proxy change is proposed; its deployable source and rollback revision remain unavailable locally.

Earlier cold-start tests remain customer **30/30** and admin **34/34**; they were not rerun. Current lockfile `npm audit --package-lock-only` returned zero reported vulnerabilities for customer (338 dependencies) and admin (385). Both Vite builds passed locally with explicit HTTP settings and full source revision `8fe3b27125224346444462d017c78f1e152417a3`; this is advisory coverage and local build evidence, not hosted acceptance.

## Read-only feasibility gate

1. In the Neon console select project `lively-surf-17058201`, branch `phase05-staging` (`br-fancy-fire-aw8htf3l`) and database `neondb`; match the supplied endpoint host to the console branch. Confirm the default Production branch is different. Match the running Development AppSail `DB_URL` **database, endpoint and branch** without printing credentials. Confirm no other services or jobs use the proposed `neondb_v59` name.
2. The protected-vault read-only runner executed equivalent aggregate SQL against `neondb`. The SQL file outputs database/version, CREATE DATABASE role attribute, name collision, role counts, critical table counts and Flyway version/checksum/success only. Counts cannot prove synthetic origin. The operator attested that existing Development records are synthetic or explicitly disposable; reconcile provider references and outstanding external actions before cutover. Check provider dashboards for test/live mode and any outstanding external actions without exporting personal data.
3. Confirm account plan permits an additional database and enough logical storage/compute, new-database schema ownership, connection/SSL settings, and the new database owner. The current role reports CREATEDB and `neondb_v59` is absent. [Neon's database documentation](https://neon.com/faqs/create-new-database-neon-project) supports multiple databases on a branch; actual account permissions and quota still require console/SQL evidence. Keep the tenth branch slot reserved for an approved fresh pre-cutover recovery snapshot; do not use that slot for the V59 rehearsal.
4. Validate candidate V1–V50 checksums against old `neondb` separately with `scripts/preflight-neon-v59-readonly.ps1` after endpoint-to-branch confirmation. This preflight ran read-only and passed: V1–V50 Success with candidate checksums valid and exactly V51–V59 Pending. Old upgrade compatibility remains open after checksum validation because data migration effects still need acceptance.

## Backup and fresh database sequence — commands for separate approval

Before any create or cutover, record a current recovery window and prove a recoverable encrypted `neondb` export plus isolated PostgreSQL 18 restore. On a capable Linux machine with protected `PG* ` environment variables and an approved `age` recipient, the proposed command pattern is:

```bash
set -o pipefail
pg_dump --format=custom --no-owner --no-acl --dbname=neondb | age -r '<approved-recipient>' -o neondb-pre-v59.dump.age
sha256sum neondb-pre-v59.dump.age
age -d -i '<protected-identity-file>' neondb-pre-v59.dump.age | pg_restore --no-owner --no-acl --dbname='<isolated-pg18-restore-db>'
```

Verify source endpoint/branch, encrypted archive integrity, restored Flyway V50 history and aggregate counts; record UTC cutoff, hash, retention, restore duration and access controls. Keep plaintext out of disk and logs. A separately approved Neon recovery snapshot may use the last free branch slot immediately before cutover; keep it immutable and **never migrate it**. Existing historical backup branches and `neondb` remain intact.

Only after explicit creation approval and confirmed project/branch/owner:

```bash
neon databases create --project-id lively-surf-17058201 --branch br-fancy-fire-aw8htf3l --name neondb_v59 --owner-name '<confirmed-owner-role>'
```

Match the supplied branch ID to the selected console branch immediately before using this command; CLI context/default branch must not be relied on. Alternatively use a reviewed `CREATE DATABASE neondb_v59 OWNER ...` in a verified Development session with a role permitted to create databases. Neither command has run. Verify the new connection reports `current_database() = neondb_v59`, PostgreSQL 18.7, empty application schema and the exact Development endpoint. Use a distinct migration role and process-scoped `FLYWAY_URL`, `FLYWAY_USER`, `FLYWAY_PASSWORD`; check URL with `Assert-NeonDevJdbcEndpoint` for **neondb_v59**. The V50-pinned migration script is forbidden for this operation. After separate migration approval:

```powershell
# In gullygroom_backend, only after asserting project/branch/host/database and empty history.
mvn -ntp flyway:info
mvn -ntp flyway:migrate '-Dflyway.target=59'
mvn -ntp flyway:validate
mvn -ntp flyway:info
```

Require exactly V1–V59 successful, no failed/missing/outdated/future rows, schema/JPA validation and a fresh candidate backend startup against only the new DB. The new DB procedure does not exercise old V50→V59 data migrations.

## Synthetic setup and cutover

Provision only separately approved synthetic Customer, Owner, Staff and MFA Admin accounts through the normal Development flows. Verify invitation ownership, staff membership, MFA enrollment/recovery and role denial using test addresses and non-delivering sinks until delivery testing is approved. Never copy old password hashes, refresh sessions, financial rows, payment IDs, media object references or private documents. Record synthetic IDs and provider mode without exposing credentials.

Use a dedicated Development Redis instance/namespace verified to isolate rate-limit and SMS keys; the source uses hard-coded `gg:rl:` and `gg:sms:` prefixes, so sharing the existing Redis endpoint can mix old/new state. Do not `FLUSHDB` or delete keys. New DB has no refresh sessions; plan explicit logout/relogin, rotate Development-only token/session secrets if needed, and verify revoked old cookies cannot renew. Verify CORS, cookie domain/SameSite/Secure and CSRF when choosing the API origin.

Keep Razorpay in Test Mode, booking email/SMS non-sending and private document storage disabled until their own acceptance. Do not carry over old provider webhooks, media references or outbox jobs. Identify every worker/scheduler and financial dispatch control in the deployed configuration; hold old/new workers so only the intended database claims work. Observe webhook endpoint and provider event boundary before releasing dispatch. No blind retry of booking or financial writes; reconcile authoritative status and idempotency keys.

## Three artifacts and rollback

Local candidate artifacts from checkpoint `8fe3b27`:

| Component | Artifact | SHA-256 | Limitation |
| --- | --- | --- | --- |
| Backend | `gullygroom_backend/target/gullygroom-backend-0.1.0-SNAPSHOT.jar` | `1BAFA2DD0646E213CC2D2EBC5ED954691976E480FEC33FF52A477EF630BAFCD3` | Tests skipped for packaging; AppSail image archive/digest still required. |
| Customer Slate | `.release-be8/customer-slate-8fe3b27.zip` | `41A8F249A42520C68CC243619A478894F3D792333DA73F0D4CBB465321DEC554` | Local archive; working custom-domain route verified, candidate client behavior not deployed. |
| Admin Slate | `.release-be8/admin-slate-8fe3b27.zip` | `A2D88C393424491FE35F729964B97EC6742DFBF3CA6AE6216C0C7B4DF8EE46E7` | Local archive; working custom-domain route verified, candidate client behavior not deployed. |

Before approval, record the currently deployed AppSail image digest and both Slate release IDs, plus immediately restorable older artifacts and settings. Build the AppSail image from the hashed JAR and pinned source on a capable machine, hash its exact deployable archive, and scan it. Do not substitute the JAR for an AppSail image.

Rollback requires coordinated routing to preserved `neondb` V50, its **V50-compatible** prior backend image and both prior Slate releases. The new V59 backend must never start against the old V50 database. Stop or fence new workers first; after cutover, record all new bookings, payments, refunds, provider callbacks, media and notifications. Reconcile external effects before reverting traffic. Old DB will lack new writes; do not silently lose or replay them. If material writes exist, prefer a reviewed forward fix or an explicit data reconciliation plan over automatic rollback. Restore old Redis/session behavior without reviving revoked tokens. Test routing, auth, health and financial state after any rollback.

## Missing approval evidence

Need only: (a) provider-mode and external-effect reconciliation for the attested synthetic/disposable records; (b) endpoint-to-branch and AppSail mapping, account quota and actual AppSail DB target; (c) current recovery window and encrypted export/isolated restore proof; (d) old AppSail and two old Slate artifact/revision IDs plus worker/provider configuration state; (e) existing Worker source/revision and authenticated custom-domain acceptance. The already supplied PG18.7, neondb V1–V50, project, branch name, 9/10 branch use and Slate settings are recorded and need not be resent. Preserve the working proxy unchanged; its source/revision review remains outstanding.
