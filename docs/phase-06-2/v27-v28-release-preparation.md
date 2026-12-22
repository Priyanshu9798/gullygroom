# V27 to V28 migration safety review and release preparation

Status: local review prepared; no hosted database or deployment action performed. Phase 07 remains on hold.

## Migration review

V27 (`V27__customer_review_eligibility.sql`) replaces the `eligible_ratings` view, replaces `enqueue_retention()`, and replaces the `retention_after_proof` trigger. It changes future retention scheduling and review-media guard behavior. It does not alter table shape. Review production trigger definitions and expected retention behavior before release; do not replay or manually apply this script outside Flyway.

V28 (`V28__private_verification.sql`) adds six columns to `shop_documents`: `scan_state` with a `PENDING` default and check constraint, nullable `document_type` with a format check, nullable provider/version/replacement/expiry fields, a self-reference on `replaces`, and a compound state check. It creates `document_verification_reviewers` and `document_verification_events` with user/document foreign keys. It does not backfill legacy rows. Existing rows therefore retain null `document_type` and are inaccessible to the managed-document path. No legacy document becomes approved or downloadable through this migration.

Review findings and operational risks:

- V28 is additive, but `ALTER TABLE` needs a lock. Measure lock acquisition and migration duration on a populated PG18 copy with production-like document row counts and concurrent traffic.
- The new constraints must validate existing rows. Preflight the current `shop_documents` data against the new state rule on an isolated copy; do not “fix” hosted rows as part of preflight.
- Confirm that the app release keeps document storage disabled, and that no reviewer rows are provisioned by migration. Reviewer grants require a separate audited administrative action.
- V27 changes trigger behavior, so verify retention-job counts and representative receipt transitions on a disposable V27 fixture before and after V27. Avoid generating real customer notifications.
- V28 is forward-only for release planning. A V27 binary must not be assumed compatible after V28 commits. Prefer a tested V28-compatible forward fix. Restoring a V27 backup requires a separately approved recovery and reconciliation of all later writes and provider objects.

## Required preflight before any separately approved release

1. Identify the exact active hosted database endpoint and branch from authoritative deployment configuration. The earlier endpoint-to-branch and V27 history evidence is historical and must be refreshed read-only.
2. Capture current backend/frontend revisions, immutable image/JAR digests, runtime configuration names and flags without printing secret values. Confirm the backend artifact is V28-compatible and identify a verified V27-compatible fallback for failures before V28 commits.
3. Confirm a protected independent backup and a recent recovery point. Restore it into an isolated PG18 instance and verify Flyway checksums, row counts, grants, booking/payment/event invariants and application readiness. Do not use the hosted branch for rehearsals.
4. Run the migration test suite on fresh and populated V27 fixtures, including Flyway validate, V27-to-V28 upgrade, idempotent startup, document legacy-row inaccessibility, reviewer authorization boundaries, and V27 retention trigger transitions. Record migration duration and lock behavior.
5. Check pending migrations and Flyway history on the exact target immediately before approval. No `repair`, checksum edits, manual SQL application, migration deletion, or schema-history rewrite.
6. Prepare a single-worker-generation cutover, write/drain coordination, liveness/readiness and protected-route checks, observability, stop conditions, and recovery owner. Keep ingestion, cleanup, and document storage disabled unless each has separate acceptance and approval.
7. Reconcile V28 document storage/key/configuration prerequisites and any outstanding hosted 503 or image/deployment identity evidence. Delivery PASS does not close those gates.
8. Present the final diff, migration verification results, exact artifacts, backup restore evidence, runtime flag plan and rollback/forward-fix procedure for explicit release approval. Do not push, merge, migrate hosted data, or deploy as part of this preparation.

## Current acceptance boundary

Existing-asset Cloudinary delivery is accepted for the five recorded requests in [media acceptance](media-acceptance.md). Full upload policy, original privacy, provider deletion/cleanup, private-document workflow and hosted deployment remain open. No Phase 07 work is authorized by this plan.
