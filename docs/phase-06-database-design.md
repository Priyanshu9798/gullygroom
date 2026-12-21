# Phase 06 database design

All migrations are forward only. V1 through V18 stay unchanged. See the SQL under gullygroom_backend/src/main/resources/db/migration for canonical DDL.

|Version|Tables and projections|Integrity and lookup|
|---|---|---|
|19|review_receipts, visit_reviews|The insert trigger on visit_history captures only new IN_PROGRESS to DONE online roots. Composite visit and shop FK, linked user FKs, distinct parties, immutable attribution in the application. One receipt per UUID, one rating per receipt and subject, rating 1–5, nullable body at most 500 characters, revision and checked visibility. Deleted rows must have null body and rating. Indexes by performer, shop, and recent published subject.|
|20|customer_favourites|Customer FK cascades on erasure. Shop and composite membership FKs. NULLS NOT DISTINCT unique triple makes null staff a single salon entry. Customer and descending identity cursor index.|
|21|booking_preferences, retention_jobs|Two false defaults. Proof transition trigger creates consented work. Primary key visit and kind, due and attempt checks. Waiting partial index, receipt cycle and rebooking cooldown indexes.|
|22|visit_reviews.media_target, media_assets|Generated unique numeric destination for the existing media API. REVIEW added to the kind constraint. Trigger verifies actor, shop, state, edit window and three ready assets. Deletion schedules cleanup of pending and ready assets.|
|23|review_replies, review_reports, review_history, review_appeals|One reply and appeal per review, report key review and reporter, indexed open reports and actor rate. History key review and revision. Erasure cascades discussion content via trigger.|
|24|eligible_ratings, salon_scores, barber_scores|Live views, no materialized or Redis counters. Confirmed non-restricted published rows grouped by original shop or stable performer.|
|25|review_fraud_restrictions|Visit, ADMIN user FK, case reference, decision timestamp and fixed reason.|
|26|review_fraud_restrictions, retention_jobs|Adds decision UUID primary key, one active restriction per visit via partial unique index, all-or-none reversal fields with moderator FK and constrained reason, nullable job suppression FK. Existing V25 decisions receive UUIDs without changing their case details.|
|27|customer_review_eligibility|Updates eligible_ratings, the retention trigger and the review media guard. Customer receipt opens publication and review reminders. Rebooking and retention analytics retain both confirmations. No historical notification backfill.|

A single performer can be proven for the online root in this schema. Service lines never multiply votes. Group guest records and unidentified walk-ins cannot be claimed. If multiple linked performers per root are introduced, extend the receipt key and barber uniqueness together before accepting further identities.

## Concurrency and recovery

Confirmation and publication lock the receipt. INSERT ON CONFLICT arbitrates duplicate creation. Editing and erasure require the original revision. Replies and moderation lock the review then advance its revision with the audit insert in the same transaction. Favourites serialize on the authenticated user, so the last successfully serialized write wins. Media authorization and finalization run in separate transactions around external storage work. Do not carry database locks across provider requests.

Before a separately approved migration, capture a verified recoverable backup and validate V18 checksums. Apply once in a coordinated maintenance window, verify Flyway, then release API before UI. A pre-06 binary may reject later Flyway versions and cannot interpret REVIEW media. Recover with a schema-compatible forward fix or restore into isolated infrastructure and reconcile all writes before switching. Never remove history rows, edit applied migrations, or assume a blind downgrade preserves customer data.
