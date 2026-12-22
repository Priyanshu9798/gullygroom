# Final delivery audit | no database access or new migration

The supplied staging identity is Neon phase05-staging at V27. The owner reports two matched READY cover and gallery assets on active owner-controlled salons. This is separate from the DELETING backlog. No existing per-row evidence identified which transition scheduled a given deletion or whether its provider object still exists. No hosted query, new endpoint or provider listing was performed.

MediaLibrary.java 201–275 and 338–363 show distinct causes. A claimed finish that fails decoding or provider verification retires its ticket even when no remote blob exists. Removal and replacement retire formerly READY rows. The sweep also retires expired PENDING tickets, archived salons, archived services and detached or archived staff media. Retry starts no earlier than the grace period for pending work. A provider mismatch, disabled cleanup, an active lease or retry backoff can leave a backlog. The worker leases up to twenty jobs, requests authenticated destruction with invalidate=true, then records DELETED on success or a bounded delay on error. DELETING alone proves neither a provider outage nor a file leak. No cleanup ran against hosted assets.

For a separately authorized read-only review against an already available endpoint, return only aggregate counts. The following is prepared, not executed.

~~~sql
BEGIN READ ONLY;
SELECT kind, inspections > 0 AS claimed, asset_version IS NOT NULL AS had_version,
       attempts > 0 AS attempted, retry_at IS NULL AS unscheduled,
       retry_at <= CURRENT_TIMESTAMP AS due, count(*) AS records,
       min(updated) AS oldest_update, max(updated) AS latest_update
FROM media_assets
WHERE state = 'DELETING'
GROUP BY 1,2,3,4,5,6
ORDER BY 1,2,3,4,5,6;
ROLLBACK;
~~~

Keep IDs, provider names and object keys in the restricted investigation channel. Reconcile exact versions and ownership before considering any separate cleanup approval. Do not retry by broad prefix.

## Earlier V28 preparation

# IMG-13 | V28 update

Only V28__private_verification.sql was added. Git comparison against 78f170e shows V1–V27 unchanged. Existing endpoint-matched history recorded in hosted-validation.md remains the last hosted evidence. The supplied project name gullydgroom, PG18 and aws-us-east-1 inventory does not identify the exact active branch. No new Neon connection, endpoint activation, branch creation or hosted migration. Reconfirm the currently deployed endpoint-to-branch mapping and database before any future release. No assertion of historical asset ownership.

PostgreSQL 18.7 passed fresh V28 migration and existing populated upgrade fixtures including the explicit V27 boundary, Flyway validation and zero pending rerun. Test-only temporary plan results in performance-report.md. V28 leaves legacy document rows without document_type inaccessible. The two media ownership questions require authorized exact-ID correlation. Before any legacy PNG migration inventory only aggregate counts and sizes.

~~~sql
BEGIN READ ONLY;
SELECT count(*) AS png_count, sum(octet_length(image)) AS total_bytes,
       max(octet_length(image)) AS max_bytes
FROM shop_services WHERE image IS NOT NULL;
ROLLBACK;
~~~

Not executed on hosted data. Legacy CatalogService.upload limits the re-encoded PNG to 1 MiB and each edge to 1600. DirectoryController.java 60 still serves the original PNG. The frontend now loads it lazily through OptimizedImage only when a managed photo is absent. It can still transfer a large file for an 80 px thumbnail. Do not decode it per anonymous request. After inventory and provider acceptance, trial a bounded, reversible re-ingestion with the existing owner-authorized upload flow. Keep original bytes and endpoint, compare dimensions and download size, enable managed references per service, then revert references on failures. No backfill or deletion authorized.

## Earlier database record

# Database audit

V1 foundation, V2 identity, V3 salons, V4–5 workplace, V6–15 appointments and operations, V16–18 queue, media and policy, V19–27 reviews and retention. No migration edits or new migration required. Prior preflight matched hosted V1–18 against the v10 manifest. Reconfirm before cutover. Use [database design](../phase-06-database-design.md) and PostgresIntegrationTest for migration history, populated reconciliation and idempotent rerun.

Production Hikari maximum 15, acquisition ceiling 5 seconds. Hibernate validates the schema, open-in-view disabled. Redis connect and command limits 2 seconds. No new cache. Booking time and authorization must be evaluated under current constraints. Existing directory projection reuses the unique address join, retaining count filters and ranked order. [Prior SQL traces](../phase-05-18-hosted-reliability.md) remain historical evidence. No tuning based solely on cross-region location.

Latest read-only verification supersedes the prior V18 check. The linked Development database now matches V1–27. See [hosted inspection](hosted-validation.md).
