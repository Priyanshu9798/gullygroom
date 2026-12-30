# BE.8 fresh Development V59 migration — 30 December 2026

## Result: PASS, with one inherited `NOT VALID` constraint

The operator approved Flyway V1–V59 **only** on the newly created empty `neondb_v59` database. The target was Neon project `lively-surf-17058201`, Development branch `phase05-staging` (`br-fancy-fire-aw8htf3l`), endpoint `ep-floral-mode-awc37nom.c-12.us-east-1.aws.neon.tech`. The connected owner was `neondb_owner` on PostgreSQL 18.7. Preflight verified zero public tables and views, 59 candidate SQL files in V1–V59 order, and 59 Flyway migrations pending. The migration-file manifest SHA-256 was `e3a2be347de2606f2cb69ef480a894bf1fd86c992383fc468b7e0bc7ab4ca740`.

The guarded Flyway migration ran for **356.85 seconds**. Strict `flyway:validate` passed. Post-migration SQL reported 59 distinct history versions, highest V59, and zero failed entries. The public schema contains 90 tables, 232 indexes, 1,084 constraints and 34 user triggers. Catalog checks found zero invalid indexes and zero disabled user triggers. Both promotional publication triggers are enabled, and the V59 `queue_promotional_publication()` function body contains the `to_jsonb(new)` compatibility change.

One constraint, `invitation_shop`, has `convalidated=false`. This is the explicit `NOT VALID` foreign key in `V4__staff_chairs_services_and_scheduling.sql`; Flyway did not fail and no ad hoc validation DDL was run. It enforces new writes, but historical-row validation remains a separate decision. The fresh target had no application tables before migration.

A separate read-only connection to the preserved `neondb` confirmed **50** Flyway history entries and zero failures after the new-database migration. The encrypted V50 backup and isolated restore proof remain recorded in `BE8_ENCRYPTED_RESTORE_SUCCESS_2026-12-30.md`. No historical migration file or existing database was modified. No backend or Slate deployment, AppSail configuration switch, synthetic account provisioning, Cloudflare change, provider transaction or Production access occurred.

The V50-to-V59 **in-place upgrade** remains unverified. Fresh-database migration success does not close that acceptance item. Backend connectivity and hosted role/workflow acceptance on `neondb_v59` require later separate approvals.
