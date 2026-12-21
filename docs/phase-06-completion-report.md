# Phase 06 completion report

## A. Summary

Core implementation and local regression runs landed. Acceptance remains partial. No production release.

## B. Repository

Base feature/phase-05-booking at 32439ea4eadf7cc4a8355fd2797ecc38619f8d7c. Worktree gg-phase-06 on feature/phase-06-reviews-retention. Application b3820e1, Docker harness e907bf8. The sixteenth commit adds reports only. Resolve its exact ID with git log -1 --format=%H -- docs/phase-06-completion-report.md. Final status is recorded in the handoff.

## C. Subphase ledger

Numbers are Phase 06 suffixes. The file ledger below associates each change with its commit. Shared regression coverage also lands in 11 and 12. A dash means no new migration.

|Step|Implementation and revision|V|Local evidence and limits|
|---|---|---|---|
|01|Architecture and identity audit 57665ff|-|Baseline tests and mapping review. No historical inference.|
|02|Customer receipt and linked performer proof b4dacc7|19|reviewProofAndConsumption and reviewNoShowCannotConfirm. One identified performer per root.|
|03|Separate salon and barber reviews b4dacc7|19|reviewStrictRatingAndUnicode, refund eligibility and browser edit. Full cutoff matrix pending.|
|04|Managed photos a491e41 and scoped preview 2dc2fdd|22|Local media checks only. Live cache and delivery acceptance pending.|
|05|Replies, reports, moderation, appeals f5d34eb|23|Concurrent owner replies and browser hide, appeal and restore. Full moderator race matrix pending.|
|06|Published scores and weighted discovery 13b90f2|24|Browser average and ranked GET. Large distribution tests pending.|
|07|Account favourites 6ca0e2e|20|favouritesAreScopedAndRemovableWhenClosed and reload. Large lists need profiling.|
|08|Fresh repeat quote 9b3fa66|-|Browser slot selection. No repeat payment executed.|
|09|Opt-in in-app jobs da0fdb9|21|reviewDispatchRollbackAndOptOut and concurrent dispatch. Multi-process recovery pending.|
|10|Owner and performer analytics 9193547|-|Owner seven-day window and personal score. Other window combinations incompletely exercised.|
|11|Authorization and transaction hardening d34d827, 2dc2fdd|-|Real PostgreSQL worker and reply races, anonymous denials. No exhaustive concurrency certification.|
|12|Browser journeys and deadline display dcde7b7, 334afaa, b3820e1|-|Both browser fixtures passed. Partial device and negative-case coverage.|
|13|Docker acceptance e907bf8 and ten reports|-|Local smoke passed. Release approval outstanding.|

## D. Database

See [database design](phase-06-database-design.md) for keys, constraints, indexes and recovery. V1 through V18 unchanged. V19 through V24 passed fresh and populated local upgrade checks on PostgreSQL 17 and 18. No customer database copy or historical review backfill.

## E. Verification

[Testing evidence](phase-06-testing-evidence.md) records 131 backend and 137 frontend passes, 16 separate PG18 passes, lint, build, browser and Docker runs. [Performance](phase-06-performance-report.md) records increased script transfer and mixed route timings. No outstanding failed test in those final runs.

## F. Security and privacy

Both parties must attest. Unique subject consumption and scoped revisions guard duplicate and conflicting writes. All existing ADMIN users have moderation authority as approved. Private evidence requires authorized access. Optional reminders require consent. Personal analytics are scoped to the linked performer. See [security review](phase-06-security-review.md) and [retention](phase-06-privacy-and-retention.md). Attestation cannot rule out collusion.

## G. Readiness

Local implementation covers the main workflows. Full scope acceptance and deployment readiness remain open. Live Cloudinary and prior AppSail availability, Cloudflare 520 and image timeout issues remain unverified here.

## H. Restrictions

No GitHub push, PR, merge, deployment, hosted database change, real payment, live ingestion, Phase 05.18 or Phase 07 work.

## I. Remaining work

In addition to the ledger gaps, verify exact temporal equality, concurrent consent changes, cooldown and supersession, process interruption, reassignment and group edge cases, mobile accessibility, provider invalidation, retention and backup policy. Unidentified guests, unlinked performers and ambiguous history stay ineligible. Restricted status is a manual control. No automatic fraud detection. No claims about hosted performance.

## J. Next action

Review the remaining local acceptance matrix. Obtain separate approval before GitHub operations, staging migrations, live-provider testing or deployment. See [architecture](phase-06-architecture.md), [business rules](phase-06-business-rules.md), [API](phase-06-api-contract.md) and [frontend coverage](phase-06-frontend-coverage.md).

## File ledger through Docker verification

~~~text
57665ff Phase 06.01: audit architecture and document approved identity boundaries

docs/phase-06-architecture.md
b4dacc7 Phase 06.02-03: require dual service confirmation and support independent verified reviews

gullygroom_backend/src/main/java/com/gullygroom/operations/PublicReviews.java
gullygroom_backend/src/main/java/com/gullygroom/operations/ReviewService.java
gullygroom_backend/src/main/java/com/gullygroom/operations/Reviews.java
gullygroom_backend/src/main/resources/db/migration/V19__verified_reviews.sql
gullygroom_backend/src/test/java/com/gullygroom/operations/OperationsTest.java
gullygroom_frontend/src/VisitReview.jsx
gullygroom_frontend/src/Visits.jsx
gullygroom_frontend/src/features/public/catalog.jsx
gullygroom_frontend/src/test/reviews.test.jsx
9b3fa66 Phase 06.08: revalidate repeat selections against current appointment offers

gullygroom_backend/src/main/java/com/gullygroom/operations/Visits.java
gullygroom_frontend/src/Visits.jsx
gullygroom_frontend/src/test/visits.test.jsx
6ca0e2e Phase 06.07: persist account-scoped salon and barber favourites with explicit state writes

gullygroom_backend/src/main/java/com/gullygroom/operations/Favourites.java
gullygroom_backend/src/main/resources/db/migration/V20__customer_favourites.sql
gullygroom_backend/src/test/java/com/gullygroom/operations/OperationsTest.java
gullygroom_frontend/src/SavedList.jsx
gullygroom_frontend/src/components/shared/shell.jsx
gullygroom_frontend/src/features/operations/directory.jsx
gullygroom_frontend/src/features/public/catalog.jsx
gullygroom_frontend/src/features/workspace/customer.jsx
gullygroom_frontend/src/features/workspace/layout.jsx
gullygroom_frontend/src/lib/favourites.js
gullygroom_frontend/src/lib/utils.js
gullygroom_frontend/src/test/favourites.test.jsx
gullygroom_frontend/src/test/operations.test.jsx
da0fdb9 Phase 06.09: enqueue consent-scoped in-app reminders with transactional dispatch

gullygroom_backend/src/main/java/com/gullygroom/operations/BookingInbox.java
gullygroom_backend/src/main/java/com/gullygroom/operations/Retention.java
gullygroom_backend/src/main/resources/db/migration/V21__in_app_retention.sql
gullygroom_backend/src/test/java/com/gullygroom/operations/OperationsTest.java
gullygroom_frontend/src/Notifications.jsx
a491e41 Phase 06.04: bind managed review photos to owner and publication state

gullygroom_backend/src/main/java/com/gullygroom/operations/MediaController.java
gullygroom_backend/src/main/java/com/gullygroom/operations/MediaLibrary.java
gullygroom_backend/src/main/java/com/gullygroom/operations/PublicReviews.java
gullygroom_backend/src/main/java/com/gullygroom/operations/ReviewService.java
gullygroom_backend/src/main/resources/db/migration/V22__review_media.sql
gullygroom_backend/src/test/java/com/gullygroom/operations/OperationsTest.java
gullygroom_frontend/src/VisitReview.jsx
gullygroom_frontend/src/features/media/MediaEditor.jsx
f5d34eb Phase 06.05: enforce scoped replies, reports, audited moderation and appeals

gullygroom_backend/src/main/java/com/gullygroom/operations/PublicReviews.java
gullygroom_backend/src/main/java/com/gullygroom/operations/ReviewDiscussion.java
gullygroom_backend/src/main/java/com/gullygroom/operations/ReviewService.java
gullygroom_backend/src/main/resources/db/migration/V23__review_discussion.sql
gullygroom_backend/src/test/java/com/gullygroom/operations/OperationsTest.java
gullygroom_frontend/src/ReviewDiscussion.jsx
gullygroom_frontend/src/VisitReview.jsx
gullygroom_frontend/src/features/workspace/admin.jsx
gullygroom_frontend/src/features/workspace/owner.jsx
13b90f2 Phase 06.06: derive published scores and rank filtered discovery with a configurable prior

gullygroom_backend/src/main/java/com/gullygroom/operations/BookingReadiness.java
gullygroom_backend/src/main/java/com/gullygroom/operations/DirectoryController.java
gullygroom_backend/src/main/java/com/gullygroom/operations/Favourites.java
gullygroom_backend/src/main/java/com/gullygroom/operations/PublicReviews.java
gullygroom_backend/src/main/java/com/gullygroom/operations/Responses.java
gullygroom_backend/src/main/java/com/gullygroom/shop/PublicShopController.java
gullygroom_backend/src/main/java/com/gullygroom/shop/RatedDiscovery.java
gullygroom_backend/src/main/java/com/gullygroom/shop/ShopDtos.java
gullygroom_backend/src/main/java/com/gullygroom/shop/ShopPublicService.java
gullygroom_backend/src/main/resources/db/migration/V24__published_ratings.sql
gullygroom_backend/src/test/java/com/gullygroom/PostgresIntegrationTest.java
gullygroom_backend/src/test/java/com/gullygroom/operations/OperationsTest.java
gullygroom_frontend/src/SavedList.jsx
gullygroom_frontend/src/VisitReview.jsx
gullygroom_frontend/src/Visits.jsx
gullygroom_frontend/src/features/operations/directory.jsx
gullygroom_frontend/src/features/public/catalog.jsx
gullygroom_frontend/src/lib/api/client.js
9193547 Phase 06.10: add bounded owner and personal reputation reports

gullygroom_backend/src/main/java/com/gullygroom/operations/Reputation.java
gullygroom_backend/src/test/java/com/gullygroom/operations/OperationsTest.java
gullygroom_frontend/src/Reputation.jsx
gullygroom_frontend/src/features/operations/panels.jsx
gullygroom_frontend/src/features/workspace/admin.jsx
gullygroom_frontend/src/features/workspace/owner.jsx
d34d827 Phase 06.11: serialize reminder eligibility, harden writes and expose scoped barber reviews

gullygroom_backend/src/main/java/com/gullygroom/operations/PublicReviews.java
gullygroom_backend/src/main/java/com/gullygroom/operations/Retention.java
gullygroom_backend/src/main/java/com/gullygroom/operations/ReviewService.java
gullygroom_backend/src/main/java/com/gullygroom/operations/VisitLimits.java
gullygroom_backend/src/test/java/com/gullygroom/operations/OperationsTest.java
gullygroom_frontend/src/VisitReview.jsx
gullygroom_frontend/src/features/operations/directory.jsx
gullygroom_frontend/src/features/public/catalog.jsx
gullygroom_frontend/src/lib/favourites.js
dcde7b7 Phase 06.12: exercise dual confirmation and reputation across four browser roles

gullygroom_backend/src/test/browser/booking.cjs
gullygroom_backend/src/test/browser/reputation.cjs
gullygroom_backend/src/test/java/com/gullygroom/operations/BookingBrowserTest.java
334afaa Phase 06.12: display review deadlines and verify appeals, analytics and repeat slots

gullygroom_backend/src/main/java/com/gullygroom/operations/ReviewService.java
gullygroom_backend/src/test/browser/reputation.cjs
gullygroom_frontend/src/VisitReview.jsx
gullygroom_frontend/src/test/reputation.test.jsx
gullygroom_frontend/src/test/reviews.test.jsx
2dc2fdd Phase 06.11: gate moderation previews and cover refund, consent and reply races

gullygroom_backend/src/main/java/com/gullygroom/operations/MediaController.java
gullygroom_backend/src/main/java/com/gullygroom/operations/MediaLibrary.java
gullygroom_backend/src/main/java/com/gullygroom/operations/ReviewDiscussion.java
gullygroom_backend/src/test/java/com/gullygroom/operations/OperationsTest.java
gullygroom_frontend/src/ReviewDiscussion.jsx
gullygroom_frontend/src/features/media/MediaEditor.jsx
gullygroom_frontend/src/test/reputation.test.jsx
b3820e1 Phase 06.12: follow fresh onboarding through dual ratings and a new quote

gullygroom_backend/src/test/browser/reputation.cjs
gullygroom_backend/src/test/java/com/gullygroom/operations/BookingBrowserTest.java
gullygroom_backend/src/test/java/com/gullygroom/operations/OnboardingBrowserTest.java
e907bf8 Phase 06.13: verify local production image and sample discovery SQL costs

gullygroom_backend/src/test/phase06_smoke.py
~~~
