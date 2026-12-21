# PG18 recovery evidence and V28 boundary

On PostgreSQL 18.7 the V27 fixture restored in 2632 ms on 2026-12-21 at 18:37:27 UTC and passed the previous v10 smoke. After adding V28, a separate populated synthetic fixture restored in 1862 ms at 18:51:53 UTC and passed with the new local image. Both used a database created from template0 in disposable infrastructure. Checked migration checksum aggregate, successes, visit digest and selected counts. No hosted restore or production recovery time estimate. The current harness expects V28. Use 08f958d evidence for the earlier V27 run.

No proof that v10 accepts V28. Do not drop V28, edit history, or roll back the database under active writes. Before any authorized release quiesce API writes, scanner/upload work, schedulers, payment and notification workers, coordinate webhook replay, protect a full backup and test restoration in isolation. Preserve encryption keys separately. If V28 has committed, prefer a validated forward correction. Switch binaries only after testing that exact older build against a V28 copy with document routes disabled. A V27 snapshot restore requires separate approval and reconciliation of every later write and provider object. Keep new access disabled until audit, permission, key and object consistency are confirmed.

## Earlier V27 procedure

# Recovery procedure

Before rollout, establish maintenance on both direct and proxied routes, drain writes and all worker instances. Preserve incoming event delivery. Verify no old scheduler generation remains. Capture UTC cutoff, V27 history, AppSail archive plus configuration and Slate revision. Take an approved Neon restore point and encrypted PG18 custom dump via protected libpq service. Check checksum and restore with pg_restore --single-transaction --exit-on-error to an independently verified empty isolated PG18 server. Compare grants, row counts, booking and event invariants. Rehearse with outbound access blocked and disposable Redis. No backup or restoration executed here.

On failure gate writes, stop affected workers, capture state and determine schema version. Restore only a verified V27-compatible prior backend/frontend pair. Do not use the old V18-only v9 image or assume a tag proves identity. Prefer a forward correction. If data recovery is unavoidable, restore separately, reconcile post-cutoff writes and obtain separate cutover approval. Never overwrite the source, edit Flyway history, flush shared Redis or replay events blindly.

## R8 verified local rollback path

Source da520b6538049383bd2bd2f7b08c62ea4c9287ba per preserved v10 build manifest. The local priyanshu787/gullygroom-backend:zoho-v10 resolves to sha256:9e91715c5c981b68d7b2dcb1e198721720c6920b682b5b4508ed763a89d3e311. JAR SHA256 247d2f42429f24c9c034dbbc18415a6116b13a7a3be782ff92ea1b4e9658477e. This proves a local fallback, not the identity of the running hosted image.

ed8de6e extended image-acceptance.cjs. OnboardingBrowserTest produced a synthetic salon, resource assignments, customers and a confirmed visit. On 2026-12-21 at 15:27:54.500Z the harness took a custom-format pg_dump and restored with pg_restore --single-transaction --exit-on-error into a UUID-named database from template0 on the same disposable server. Compare migration count, successful flags, checksum aggregate, visit content digest and count, shop/user/staff counts. Dump through comparison took 1970 ms. Restored V27 passed v10 readiness, health and liveness, owner/customer login, protected readiness denial, two available offers, one unavailable offer, existing confirmation, next 09:45 IST slot and quote. Graceful exit 143, OOM false. Test database and backup removed with the disposable container. This is not a production restore duration, hosted backup or live cutover. Container logs confirm PostgreSQL 17.12. The original fixture ignored rc.pg18. Commit 269aa4e corrects the selector. The command below targets the outstanding PG18 rerun.

PowerShell from backend after building frontend with same-origin HTTP configuration. Use local playwright-core on NODE_PATH.

~~~powershell
$env:GG_BROWSER='true'
$env:GG_ACCEPT_IMAGE='sha256:9e91715c5c981b68d7b2dcb1e198721720c6920b682b5b4508ed763a89d3e311'
$env:GG_REHEARSE_RESTORE='true'
.\mvnw.cmd -o -ntp '-Drc.pg18=true' '-Dtest=OnboardingBrowserTest' test
~~~

Unset these variables before other tests. Read-only Neon project metadata reports history_retention_seconds=21600 (6h), PostgreSQL 18. This is a configured rolling window, not proof that every point or any particular restorable snapshot exists. Recheck the earliest recoverable timestamp for the target branch immediately before cutover. No hosted branch, snapshot, restore or paid resource created. Verify a protected independent backup, grants and recovery destination before deployment. Record every post-cutoff write and reconcile before routing traffic. Do not use a V18 rollback procedure.
