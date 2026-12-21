# Phase 06 release candidate acceptance

## Decision and source

Local acceptance passed on feature/phase-06-reviews-retention, tested revision `a58b1393fcbbeff59a55df9744688b7b77522e87`. The final report commit changes documentation only. PR 6, the remote branch and local HEAD were all verified at `6e1ead27e7302886780773c966e2c9e4350aae40` before work. The independent draft review and the subsequent approved eligibility decision are the basis of this batch. No remote changes made. Production approval remains open.

## Defect resolution matrix

|Finding|Correction and evidence|Limits|
|---|---|---|
|Performer veto|9ef1586. V27 gives verified customers on attributable completed online roots both editors after receipt. Browser published both and observed a public score before barber confirmation. PostgreSQL delivered an opted-in reminder before performance confirmation.|No guest backfill. Rebooking and repeat analytics still require both proofs.|
|P1 restriction race|4779053. Parent receipt locked before review. PostgreSQL observed edit, authorize, order and post-upload finalize waiting on a held restriction. Each failed after commit. Mock provider deletion verified. Reversal restored editing and ordering. Concurrent reversal, stale incident rejection, moderation and privacy deletion covered.|No deadlock observed in tested schedules. This is not exhaustive lock-order verification across arbitrary transactions.|
|P1 shared media quota|3403c6c. Separate bounded operational and review budgets. Two customers raced for one remaining review slot. Checked expiry, replacement, three pending review slots, both full-budget directions and unchanged grant rate.|Uses mocked provider. An in-flight replacement shares its predecessor's logical slot.|
|P2 HTTP guest state|fc3b8ab and 38629ac. Guest click offers sign-in without a request or saved state. Customer transition, failed-write rollback, identity switching, saved pagination and reload tested.|Guest-to-login transition used component tests. Browser persistence used authenticated sessions.|
|Detail layout and image waterfall|f6aa250. Detail provides signed public variants and can reuse public listing data. Three cold/warm pairs per build. Footer shift disappeared and one image fetch was removed.|Cold LCP still misses target. No production CDN measurements.|
|Directory and migrations|a58b139. 100 and 500 synthetic salons in 50-row pages, standard and ranked, with five distinct verified customer reviews per salon. No duplicates or missing IDs. Populated V25 reversal checked on both engines.|Backend pagination tests, not 500 rendered browser cards.|
|Release gates|Live provider, hosted availability and approved erasure/retention procedures remain outstanding.|Keep draft status pending approval.|

## Acceptance evidence

|Run|Passed|Failed / errors / skipped|Scope|
|---|---:|---|---|
|Maven offline clean verify|143|0 / 0 / 0|4m17s, including 87 OperationsTest cases and both browser tests|
|Vitest|141|0 / 0 / 0|14 files, 35.73s|
|PostgreSQL 18.7 targeted|8|0 / 0 / 0 final applicable results|Seven passed initially and one corrected pagination fixture passed separately. Overlaps main suite.|
|ESLint and production build|Both exited 0|No final lint diagnostics|Build 2.45s|

284 full-suite tests. Browser settings and local prerequisites are in [testing evidence](phase-06-testing-evidence.md). PostgreSQL 17.12 was the main suite. For 18.7 run Maven test with `-Drc.pg18=true` and `-Dtest=OperationsTest#reviewLegacyRestrictionUpgrade+directoryCoverAndPagination+reviewRestrictionSerializesAllWrites+reviewIndependentReservations,PostgresIntegrationTest#integratesRefundAndMediaHistory`.

Initial checks caught stale guest-save expectations and CRLF lint errors. Corrected the test and normalized local formatting. The first ranked fixture lacked five votes. Later fixture attempts violated workplace and overlapping customer constraints. Corrected the data to use independent participants without relaxing any checks. Full frontend and backend runs above supersede the earlier failures.

Edge desktop and mobile viewport coverage (1366 and 390 px) passed BookingBrowserTest in 46.15s and OnboardingBrowserTest in 57.93s. Fresh registration, local email, approved salon, mocked payment, controlled attendance, independent publication, later performer confirmation, saved targets and repeat quote/slot selection ran through the application. The seeded journey included replies, moderation, appeal, separate restore, fraud restriction and reversal. Six media types covered replacement, denial and deletion. Concurrent photo finishes returned 503 and 200 as expected with bounded decoder capacity. Slot search completed in 104 ms. No second charge, real delivery or physical-device testing.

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
|27|customer_review_eligibility|

Fresh databases and starts at 15, 16 and 17 passed through V18, V25 and V27 with validation and no-op repeat migration. A separate V25 fixture on each engine contained a published review, READY photo, active restriction and suppressed REBOOK job with consent enabled. V26 preserved the decision fields. The application reversal ran at V26. V27 retained the original decision, eligible rating, READY photo and suppressed job without provenance. No hosted clone or production-size migration rehearsal. V1–V26 unchanged. See [database design](phase-06-database-design.md) and [API contract](phase-06-api-contract.md).

## Local Docker run

Built with `python -u src/test/phase06_smoke.py` from the backend directory after clean verification. Dockerfile.zoho, linux/amd64 production profile, 2 CPUs, 1 GiB, disposable PostgreSQL 18.7 and Redis 7.4.12. Only loopback application access was published.

- Tag `gullygroom-backend:phase06-9630c5296163`
- Local image ID and OCI index digest `sha256:27a77e720701a3c0e95a6abff19561f3a9fcb78ad78a74dc00a13590306ddd64`
- linux/amd64 manifest `sha256:ab3fc8500b37fb5210961e3204d3783431734ddcafae26be46c891931c243cb3`
- Host JAR, image label and /app/app.jar matched SHA-256 `9630c5296163363c33183513bb71e82b23029bc3534405d9640594d55384d094`.
- Readiness 200 in 12.03s, 27 successful migrations. Public directory, ranked directory and review feed returned 200. Anonymous moderation queue, favourites, membership, reputation and active restriction reads returned 401.
- One post-request sample measured 324.2 MiB and 0.57% CPU. Peak unknown. Docker stop completed in 2.34s. Spring logged graceful shutdown, supervisor completed within grace, exit 143 and OOMKilled false. In-flight drain under sustained load was not tested.

## Performance

[Performance report](phase-06-performance-report.md) contains all 12 salon-detail samples. Cold median LCP 3611 → 3457 ms, CLS 0.313 → 0, image transfer 184348 → 92174 bytes and requests 20 → 19. Warm LCP remained about 1381 ms with zero image transfer. Warm CLS 0.313 → 0. JavaScript grew by 307 transfer bytes. Cold LCP still exceeds 2500 ms.

Local PG17 median/p95 milliseconds over 20 calls after warmup were 6.614/15.539 for a second page from 1002 favourites, 1.945/2.301 for membership, 1.046/1.419 for salon rating and 13.718/17.263 for owner reputation. The latter two used one rated visit for the selected salon. Docker empty-directory, ranked and public review GET medians were 16.17, 10.50 and 12.315 ms.

## Approval-only rollout and recovery

1. Resolve [account deletion and retention](phase-06-privacy-and-retention.md) before launch. Approve retention periods, anonymization, incident access, provider purge, holds, backups and restore-time erasure reconciliation. No irreversible policy is selected. Live media acceptance, hosted availability and layout stability remain open.
2. Obtain separate approvals for repository operations, artifact publication, staging migration, provider testing and deployment. Verify the exact approved artifacts and a restorable backup. Repeat the local populated upgrade on an approved isolated restore before hosted use.
3. Quiesce writes and old reminder workers. Validate applied checksums. Start one approved backend with Flyway enabled, verify V27 and readiness, then roll out matching backend instances. Avoid mixed writers. Release the matching frontend with same-origin API routing and refresh cached assets. Earlier clients may fetch all pages and earlier servers lack membership and reversal routes.
4. Verify anonymous denials, ADMIN-only controls, visible membership, review projections, reminders, readiness and error rates before reopening writes. Keep live ingestion off pending separate acceptance.
5. On failure, stop writes and workers, preserve evidence and use a V27-compatible forward fix. For an incorrect restriction use the audited correction workflow. Never edit audit rows or Flyway history. For incompatible schema rollback restore the verified pre-upgrade backup into isolation, reconcile subsequent booking, payment, consent and moderation writes and validate the matching old API/UI before cutover. No blind binary downgrade.

All activity was local. No publication, merge, hosted data change, deployment, live provider operations, Phase 05.18 or Phase 07 work.

## Changed files by correction

~~~text
9ef1586 Allow verified customer receipt to unlock publication and review reminders independently

gullygroom_backend/src/main/java/com/gullygroom/operations/PublicReviews.java
gullygroom_backend/src/main/java/com/gullygroom/operations/Retention.java
gullygroom_backend/src/main/java/com/gullygroom/operations/ReviewDiscussion.java
gullygroom_backend/src/main/java/com/gullygroom/operations/ReviewService.java
gullygroom_backend/src/main/resources/db/migration/V27__customer_review_eligibility.sql
gullygroom_backend/src/test/browser/reputation.cjs
gullygroom_backend/src/test/java/com/gullygroom/PostgresIntegrationTest.java
gullygroom_backend/src/test/java/com/gullygroom/operations/OperationsTest.java
gullygroom_backend/src/test/phase06_smoke.py
gullygroom_frontend/src/VisitReview.jsx
gullygroom_frontend/src/test/reviews.test.jsx
4779053 Serialize receipt, review and attachment changes and retire denied provider uploads

gullygroom_backend/src/main/java/com/gullygroom/operations/MediaLibrary.java
gullygroom_backend/src/main/java/com/gullygroom/operations/ReviewDiscussion.java
gullygroom_backend/src/main/java/com/gullygroom/operations/ReviewService.java
gullygroom_backend/src/main/java/com/gullygroom/operations/SalonAccess.java
gullygroom_backend/src/main/resources/db/migration/V27__customer_review_eligibility.sql
gullygroom_backend/src/test/java/com/gullygroom/operations/OperationsTest.java
3403c6c Reserve separate salon and review media slots including pending replacements and expiry

gullygroom_backend/src/main/java/com/gullygroom/operations/MediaLibrary.java
gullygroom_backend/src/test/java/com/gullygroom/operations/OperationsTest.java
fc3b8ab Offer customer sign-in instead of transient guest saves in HTTP mode

gullygroom_frontend/src/features/public/catalog.jsx
gullygroom_frontend/src/lib/favourites.js
gullygroom_frontend/src/test/favourites.test.jsx
f6aa250 Deliver responsive covers with salon details and stabilize the loading layout

gullygroom_backend/src/main/java/com/gullygroom/shop/ShopDtos.java
gullygroom_backend/src/main/java/com/gullygroom/shop/ShopPublicService.java
gullygroom_backend/src/test/java/com/gullygroom/operations/OperationsTest.java
gullygroom_frontend/src/components/shared/shell.jsx
gullygroom_frontend/src/components/shared/ui.jsx
gullygroom_frontend/src/features/media/OptimizedImage.jsx
gullygroom_frontend/src/features/operations/directory.jsx
gullygroom_frontend/src/features/public/catalog.jsx
gullygroom_frontend/src/lib/api/client.js
38629ac Verify HTTP discovery cannot simulate a guest save

gullygroom_frontend/src/test/http-workspace.test.jsx
a58b139 Rehearse populated V25 recovery and page 100 and 500 rated salons with distinct participants

gullygroom_backend/src/test/java/com/gullygroom/operations/OperationsTest.java

Documentation commit
docs/phase-06-api-contract.md
docs/phase-06-architecture.md
docs/phase-06-business-rules.md
docs/phase-06-database-design.md
docs/phase-06-frontend-coverage.md
docs/phase-06-performance-report.md
docs/phase-06-security-review.md
docs/phase-06-release-candidate.md
~~~

## PR 6 follow-up — quota expiry and owner lock order

[Independent review](https://github.com/Priyanshu9798/gullygroom/pull/6#issuecomment-7902638432) against b444525f26ff76d7f96922b2fc3af678029b1860. Corrected application and tests at 126d679249e71a78ffa6204c6d4244747919f452. This section supersedes the earlier backend and artifact results for this revision.

### Reproduction and correction

Three new PostgreSQL 17 cases ran on the original implementation. Two assertions failed and the opposite owner ordering passed. The tests measured wait locations without deliberately waiting for a deadlock victim.

- In OperationsTest.reviewFinalizationHoldsBudgetAcrossExpiry, the first customer's transaction paused after writing READY but before commit. A controlled application clock advanced from one second before expiry to one second after. A separate session still saw expired PENDING. On the baseline, the second customer's authorization completed instead of waiting. The test detects this unsafe window without uploading a second blob. MediaLibrary now uses the same transaction advisory lock for review authorization and finalization, after receipt and review access, before the final pending expiry check. The lock spans commit. Decoder and storage work stay outside the transaction. The corrected test observed a wait on pg_advisory_xact_lock, rejection after release and exactly one READY row for a one-slot salon.
- In OperationsTest.reviewSameOwnerReportAndReply, the first transaction holds the owner's user row. On the baseline a competing reply waited at the reply INSERT, after acquiring review locks. The reverse schedule already serialized safely. ReviewDiscussion now locks the active actor before the receipt and review for reply, reply removal and report. Existing owner checks, revision checks and report throttling remain. In both corrected schedules the waiting SQL locks the actor first, an independent NOWAIT probe can still acquire the receipt, and both operations finish with one reply, one report and one reply history entry. Duplicate reports still conflict.
- V1–V27, booking logic, quota limits and customer deletion paths were unchanged. No advisory lock was added to provider network calls.

### Final verification

- Maven offline clean verify, PostgreSQL 17.12, Redis and browser fixtures enabled, passed 146 tests in 4m18s. Zero failures, errors or skips. Includes 90 operations cases, nine PostgreSQL integration cases, BookingBrowserTest (50.20s) and OnboardingBrowserTest (58.73s).
- Additional PostgreSQL 18.7 targeted run passed seven overlapping cases in 57.453s, zero failures, errors or skips. Reproduce from the backend with `./mvnw -o -ntp -Drc.pg18=true '-Dtest=OperationsTest#reviewFinalizationHoldsBudgetAcrossExpiry+reviewSameOwnerReportAndReply+reviewIndependentReservations+reviewRestrictionSerializesAllWrites+reviewConcurrentDispatchAndOwnerReplies+reviewProofAndConsumption' test`.
- Built with `python -u src/test/phase06_smoke.py` after verifying the backend tree matched 126d679. Production profile, linux/amd64, 2 CPUs, 1 GiB, disposable PostgreSQL 18.7 and Redis. Tag `gullygroom-backend:phase06-e002ce5ebf09`.
- Local image ID / OCI digest `sha256:ef82c049af3b21ed761d5b27b9dad98ab6b60ecb6a76532913a2c2dd55ed4b6f`. Platform manifest `sha256:eab8a1b4f3e0ced2ed3a0071646bda2ce440affa79f6a94ef2b70d120a1f212f`.
- Host JAR, image label and packaged JAR SHA-256 matched `e002ce5ebf0945cfff98f72ae4a98acb7735da17f177cfa1c204cbef4e7387d5`. Readiness 200 after 12.21s, 27 migrations, three public responses 200, five anonymous protected reads 401. One sample showed 324.3 MiB and 0.68% CPU. Graceful shutdown logged in 2.32s, supervisor exit 143, no OOM kill.
- The deterministic schedules passed on both engines. They do not prove universal deadlock freedom. Sustained contention, peak memory, live storage, hosted infrastructure and production traffic were not exercised. No standalone frontend or Lighthouse reruns. No remote operations beyond reading the review.
