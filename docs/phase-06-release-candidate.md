# Phase 06 release candidate acceptance

## Decision and source

Local functional acceptance passed. Production sign-off remains open. This report supersedes earlier Phase 06 run counts.

- Branch `feature/phase-06-reviews-retention`, starting revision `66fdfa371d86505cba04750ce6578b915e189e42`
- Tested application, browser and Docker harness revision `664d00c9461b0f6bb0bdd11ee0c9491e5919c5db`. The subsequent documentation commit changes no executable inputs.
- Phase 05 comparison `32439ea4eadf7cc4a8355fd2797ecc38619f8d7c`. Git migration diff shows additions only from V19. V1–V18 match this baseline and V19–V25 match the starting revision.

## Acceptance evidence

|Run|Passed|Failed / errors / skipped|Scope|
|---|---:|---|---|
|Maven offline clean verify|139|0 / 0 / 0|5m33s, includes 83 OperationsTest cases, both browsers and PostgreSQL 17.12 integration|
|PostgreSQL 18.7 targeted|6|0 / 0 / 0|Four upgrade paths and two correction cases, overlapping the main suite|
|Vitest|140|0 / 0 / 0|14 files, two workers, 35.95s|
|ESLint and production build|Both exited 0|No lint diagnostics|Production build 2.35s|

Used the local test setup in [testing evidence](phase-06-testing-evidence.md) with GG_BROWSER=true, UTC browser, Asia/Kolkata JVM and disabled live ingestion. The additional Maven selector used `-Drc.pg18=true` and `-Dtest=OperationsTest#reviewFraudRestriction+reviewCorrectionPreservesOptOut,PostgresIntegrationTest#integratesRefundAndMediaHistory`.

BookingBrowserTest (46.53s) and OnboardingBrowserTest (61.13s) used Edge at 1366 and 390 pixels. Combined coverage includes fresh local registration and verification, salon setup, mocked checkout, controlled attendance completion through application actions, dual confirmation, salon and performer reviews, saved targets after reload and fresh repeat quote/slot selection. No repeat charge. The seeded journey included reporting, hiding, appeal, separate restoration, mobile ADMIN restriction and correction with public rating checks. Fresh onboarding included six media types, replacement, ownership denial, reload and deletion using local fixtures. Review photo gating after correction was verified in the backend suite. These runs do not certify real providers or physical devices.

## Correction and favourites

Active ADMIN access is required. The current incident UUID, receipt lock and conditional update guard stale and simultaneous reversals. One of two concurrent corrections succeeded. The original record survived. A stale correction could not lift a new incident. Hidden content and its media stayed unavailable until a separate moderation restore. Suppressed jobs resume only with known provenance, current consent and applicable eligibility. Opting out and back in did not resurrect cancelled work. An eligible reminder dispatched once. V25 suppressions lack provenance and stay suppressed. No automatic recreation of old jobs or previously delivered messages.

Saved items use a descending ID cursor and a 30-row maximum. Explicit navigation fetches another page. Visible targets can resolve exact membership beyond page one using account-scoped lookups. The frontend simulated 10,000 items and verified first-page and membership calls before navigation. The backend exercised 1,002 saved targets and another customer. The exact total count and requests proportional to visible targets remain scaling costs.

## Database

|Version|Migration|
|---|---|
|19|verified_reviews|
|20|customer_favourites|
|21|in_app_retention|
|22|review_media|
|23|review_discussion|
|24|published_ratings|
|25|review_fraud_restrictions|
|26|review_restriction_recovery|

Fresh databases and starts at 15, 16 and 17 progressed through V18, V25 and V26 on PostgreSQL 17 and 18. Checks included a populated legacy shop, Flyway validation and zero migrations on repeat. No hosted clone or production-size migration rehearsal. The upgrade fixture did not contain a historical V25 fraud decision. V26 adds incident IDs and reversal fields without deleting the original restriction records. See [database design](phase-06-database-design.md) and [API contract](phase-06-api-contract.md).

## Local Docker run

Built with `python -u src/test/phase06_smoke.py` from the backend directory after clean verification. Dockerfile.zoho, linux/amd64 production profile, 2 CPUs, 1 GiB, disposable PostgreSQL 18.7 and Redis 7.4.12. Only loopback application access was published.

- Tag `gullygroom-backend:phase06-c8a904320473`
- Local OCI index digest `sha256:41cf3b51c0173aeb8d2adf21f4aeefed2930cb752d5c2f8d62d013e3a53c8362`
- linux/amd64 manifest `sha256:b55febd494403bf1cb9684db561868ba66e0f0dcd6856bdaddb2edad5d7260c7`
- Host JAR, image label and /app/app.jar matched SHA-256 `c8a904320473c00c188a44ce467e52466691a96971a5d8e0c1c73a84f015bc5a`.
- Readiness 200 in 13.21s, 26 successful migrations. Public directory, ranked directory and review feed returned 200. Anonymous moderation queue, favourites, membership, reputation and active restriction reads returned 401.
- One post-request sample measured 323 MiB and 0.81% CPU. Peak unknown. Docker stop completed in 2.25s. Spring logged graceful shutdown, supervisor completed within grace, exit 143 and OOMKilled false. In-flight drain under sustained load was not tested.

## Performance

Local mobile Lighthouse using headless Edge, loopback gzip, identical synthetic directory data and external fonts blocked. One home comparison and three salon comparisons. The first pair of routes overlapped the end of non-browser backend verification. The extra salon runs followed Docker shutdown.

|Metric|Phase 05|Candidate|
|---|---:|---:|
|Home score / LCP ms / CLS|85 / 3583 / 0|92 / 2959 / 0|
|Salon scores|76, 71, 65|65, 72, 68|
|Salon median LCP ms|3515|3421|
|Salon median CLS|0.239|0.313|
|JS transfer bytes|198789|209437|

Salon median score declined 71 to 68. Investigate layout shift and script growth before claiming a performance improvement. These fixture measurements cannot establish hosted causality.

Local PostgreSQL 17 samples used one warmup then 20 serial calls per path. Median and nearest-rank p95 in milliseconds.

|Path|Median|p95|
|---|---:|---:|
|Favourites second page, 1,002 targets|6.442|8.299|
|Exact membership|2.074|2.432|
|Salon score SQL|1.135|1.350|
|Seven-day owner reputation|12.090|14.693|

The score and reputation fixture had one rated visit in the selected salon. No high-volume review benchmark. Production-profile loopback median/p95 for 20 requests each on an empty database were 15.455/28.14 ms for directory, 10.735/31.51 for ranked directory and 12.725/16.39 for public reviews.

## Approval-only rollout and recovery

1. Resolve [account deletion and retention](phase-06-privacy-and-retention.md) before launch. Approve retention periods, anonymization, incident access, provider purge, holds, backups and restore-time erasure reconciliation. No irreversible policy is selected. Live media acceptance, hosted availability and layout stability remain open.
2. Obtain separate approvals for repository operations, artifact publication, staging migration, provider testing and deployment. Verify the exact approved artifacts and a restorable backup. Rehearse a populated V25 correction upgrade, including an existing restriction, before hosted use.
3. Quiesce writes and old reminder workers. Validate applied checksums. Start one approved backend with Flyway enabled, verify V26 and readiness, then roll out matching backend instances. Avoid mixed writers. Release the matching frontend with same-origin API routing and refresh cached assets. Earlier clients may fetch all pages and earlier servers lack membership and reversal routes.
4. Verify anonymous denials, ADMIN-only controls, visible membership, review projections, reminders, readiness and error rates before reopening writes. Keep live ingestion off pending separate acceptance.
5. On failure, stop writes and workers, preserve evidence and use a V26-compatible forward fix. For an incorrect restriction use the audited correction workflow. Never edit audit rows or Flyway history. For incompatible schema rollback restore the verified pre-upgrade backup into isolation, reconcile subsequent booking, payment, consent and moderation writes and validate the matching old API/UI before cutover. No blind binary downgrade.

All activity was local. No publication, merge, hosted data change, deployment, live provider operations, Phase 05.18 or Phase 07 work.
