# BE.8 fresh V59 Development plan — 30 December 2026

## Decision and evidence boundary

**BLOCKED for execution.** This is a fresh database proposal, not approval to create or change a hosted resource. Preserve Development `phase05-staging/neondb` at V50 through cutover and rollback review. Do not touch the separate Production default branch or delete historical branches. Historical V50→V59 upgrade acceptance remains **unverified** even if a fresh V59 database passes.

Operator console evidence identifies Neon project `gullygroom` / `lively-surf-17058201`, selected Development branch `phase05-staging`, PostgreSQL 18.7, `neondb`, and successful Flyway V1–V50. Nine of ten branch slots are occupied and historical backup branches are visible. The current endpoint host, branch ID recheck, restore window, database-create role and quota are not yet independently confirmed. No Development records were queried here: their exclusively synthetic/disposable status and aggregate counts are **unverified**. The operator's willingness to discard old test data is not a deletion instruction or proof that all records are synthetic.

The supplied Slate panels show **empty environment variable lists**, with customer React + Vite, CLI source, root `./`, output `dist`, `npm install`, `npm run build`, Node 22. No new deployed revision is inferred. Existing URLs remain customer `https://gullygroom-frontend-ambthhjm.onslate.in` and admin `https://gullygroom-admin-dzbtlozh.onslate.in`. Bounded read-only GETs to each `/api/v1/status` returned **200 text/html** beginning with `<!doctype html>`, not backend JSON. Both sites currently route that API path to the SPA fallback. This is a confirmed deployment blocker. Choose and verify an authorized same-origin API proxy or a reviewed absolute Development API URL with correct CORS/cookie/CSRF policy before frontend release. A site root 200 alone is insufficient.

Earlier cold-start tests remain customer **30/30** and admin **34/34**; they were not rerun. Current lockfile `npm audit --package-lock-only` returned zero reported vulnerabilities for customer (338 dependencies) and admin (385). Both Vite builds passed locally with explicit HTTP settings and full source revision `8fe3b27125224346444462d017c78f1e152417a3`; this is advisory coverage and local build evidence, not hosted acceptance.

## Read-only feasibility gate

1. In the Neon console select project `lively-surf-17058201`, branch `phase05-staging` and database `neondb`; record the actual branch ID and endpoint host. Confirm the default Production branch is different. Match the running Development AppSail `DB_URL` **database, endpoint and branch** without printing credentials. Confirm no other services or jobs use the proposed `neondb_v59` name.
2. Run `scripts/neon-dev-v50-disposability-readonly.sql` using a read-only role on `neondb`. It outputs database/version, CREATE DATABASE role attribute, name collision, role counts, critical table counts and Flyway version/checksum/success only. Counts cannot prove synthetic origin: the operator must attest that all existing users, shops, bookings, payments, refunds, settlements, documents and provider references are synthetic or explicitly disposable, including records created by prior hosted tests. Check provider dashboards for test/live mode and any outstanding external actions without exporting personal data.
3. Confirm account plan permits an additional database and enough logical storage/compute, the selected role can create a database and schema objects, connection/SSL settings, and the new database owner. [Neon's database documentation](https://neon.com/faqs/create-new-database-neon-project) supports multiple databases on a branch; actual account permissions and quota still require console/SQL evidence. Keep the tenth branch slot reserved for an approved fresh pre-cutover recovery snapshot; do not use that slot for the V59 rehearsal.
4. Validate candidate V1–V50 checksums against old `neondb` separately with `scripts/preflight-neon-v59-readonly.ps1` after endpoint and branch-ID confirmation. This preflight is read-only and expects V51–V59 pending; it has **not been run** because no verified endpoint/credential was available. Old upgrade compatibility remains open after checksum validation because data migration effects still need acceptance.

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

Reconfirm the branch ID before using this command; CLI context/default branch must not be relied on. Alternatively use a reviewed `CREATE DATABASE neondb_v59 OWNER ...` in a verified Development session with a role permitted to create databases. Neither command has run. Verify the new connection reports `current_database() = neondb_v59`, PostgreSQL 18.7, empty application schema and the exact Development endpoint. Use a distinct migration role and process-scoped `FLYWAY_URL`, `FLYWAY_USER`, `FLYWAY_PASSWORD`; check URL with `Assert-NeonDevJdbcEndpoint` for **neondb_v59**. The V50-pinned migration script is forbidden for this operation. After separate migration approval:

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
| Customer Slate | `.release-be8/customer-slate-8fe3b27.zip` | `41A8F249A42520C68CC243619A478894F3D792333DA73F0D4CBB465321DEC554` | Local archive; live API routing currently wrong. |
| Admin Slate | `.release-be8/admin-slate-8fe3b27.zip` | `A2D88C393424491FE35F729964B97EC6742DFBF3CA6AE6216C0C7B4DF8EE46E7` | Local archive; live API routing currently wrong. |

Before approval, record the currently deployed AppSail image digest and both Slate release IDs, plus immediately restorable older artifacts and settings. Build the AppSail image from the hashed JAR and pinned source on a capable machine, hash its exact deployable archive, and scan it. Do not substitute the JAR for an AppSail image.

Rollback requires coordinated routing to preserved `neondb` V50, its **V50-compatible** prior backend image and both prior Slate releases. The new V59 backend must never start against the old V50 database. Stop or fence new workers first; after cutover, record all new bookings, payments, refunds, provider callbacks, media and notifications. Reconcile external effects before reverting traffic. Old DB will lack new writes; do not silently lose or replay them. If material writes exist, prefer a reviewed forward fix or an explicit data reconciliation plan over automatic rollback. Restore old Redis/session behavior without reviving revoked tokens. Test routing, auth, health and financial state after any rollback.

## Missing approval evidence

Need only: (a) read-only aggregate count output and operator synthetic/disposable attestation; (b) confirmed Development endpoint, branch ID, role permissions, database/quota and actual AppSail DB target; (c) current recovery window and encrypted export/isolated restore proof; (d) old AppSail and two old Slate artifact/revision IDs plus worker/provider configuration state; (e) a reviewed routing correction where both Slate `/api/v1/status` paths return backend JSON. The already supplied PG18.7, neondb V1–V50, project, branch name, 9/10 branch use and Slate settings are recorded and need not be resent.
