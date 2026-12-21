# Phase 06.01 architecture and implementation plan

Base 32439ea4eadf7cc4a8355fd2797ecc38619f8d7c matched local and remote feature/phase-05-booking. Isolated feature/phase-06-reviews-retention in gg-phase-06. Existing gullygroom, gg-booking and gg-staff worktree changes remain outside this branch. Flyway through V18 applied to disposable PostgreSQL 17.

## Coverage at branch point

|Area|Classification|Evidence and implications|
|---|---|---|
|Customer, owner, staff and administrator|Fully implemented for existing roles|UserRole and SalonAccess check active principals and shop relationships. Visits models reception as a membership permission.|
|Moderation|Missing|No SUPER_ADMIN. Neither ADMIN nor reception implicitly qualifies. Explicit authority decision required before exposing moderation, appeals and audit screens.|
|History, line items, attendance, cancellation and no-show|Fully implemented for booking|Visits groups gg_visits by root. VisitActions records DONE in visit_history. Use recorded, never scheduled finishes. Allocation validates current inventory.|
|Recipient and actual performer|Conflicting|V7 and V9 identify the organizer and unnamed-account guest rows. visit_items describes treatments. VisitActions allows owner completion and assigned staff actions. Neither actor nor assignment proves performance. booking_inbox recipients are not evidence. Fail closed pending approval for new proof.|
|Payment and refund|Fully implemented for booking|VisitPayments and RefundQueue operate separately. No payment or refund state alone proves or invalidates service.|
|Reviews, replies, salon and barber ratings, ranking|Missing in HTTP mode|public/reviews.jsx and catalog.jsx use mocks/engine ratings. No verified review domain through V18. No basis for reputation in owner, staff or admin workspaces.|
|Media|Partially implemented|MediaLibrary, MediaEditor and PhotoIngestion bound existing uploads. No review type or review visibility checks. Keep ingestion off.|
|Favourites|Conflicting|lib/utils.js reads browser-wide IDs. shell.jsx, catalog.jsx and account route share them. Never import anonymous IDs into an account.|
|Repeat booking|Partially implemented|Visits.jsx opens a generic services link. Use live options and quote, not the mock wizard.|
|Notifications|Partially implemented|V14 booking_preferences controls appointment email. BookingInbox scopes by recipient, Notifications.jsx invalidates inbox keys. No independent retention consent or cycle suppression.|
|Audit, privacy and caches|Partially implemented|History records booking changes, not moderation. No review erasure or tombstones. Scope React Query keys to identity and invalidate after writes.|
|Hosted verification|Deferred|Phase 05.18 infrastructure and live provider operation excluded.|

## Implementation order and boundaries

1. Extend booking_preferences with two false defaults. Customer-only writes set one preference per statement. Reuse inbox for in-app delivery only after verified eligibility. Serialize dispatch and revocation on the recipient, unique by logical cycle, recheck conditions after commit.
2. Add account-owned salon and stable barber references with unique constraints, ordered writes and paged reads. Mark inactive targets unavailable and removable. Use current offers to seed repeat composition with explicit fallback, then fresh slot and quote.
3. After identity approval, bind immutable completion evidence to booking root, shop, verified customer and performer. No historical inference. Separate optional salon and barber ratings with unique opportunities, revision checks, row locks and content erasure. Attach at most three private managed assets under the same lock. Owner writes one reply for own shop only. Reports leave publication intact. Restrict audited moderation to approved authority and one appeal.
4. Project published aggregates into discovery in batches, index subject and publication date, measure plans before caching. Owner receives bounded shop aggregates, barber only self. Avoid customer-level analytics.
5. Exercise migrations on fresh and populated PostgreSQL, concurrency and rollback with Testcontainers, React state and stale requests with Vitest, then desktop/mobile browser and disposable Docker acceptance. No live external integrations.

Use additive migrations starting V19. Preserve V1–V18. Recover by disabling new writers and retaining data with a schema-compatible binary. Verify Flyway compatibility before rollback or restore a tested backup offline with reconciliation. Never drop customer records as an application rollback.

## Approved decisions after audit

The user authorized all existing ADMIN accounts as the Super Admin equivalent for Phase 06. Require active status on each privileged operation. The user also approved separate customer receipt and linked barber performance confirmations for future visits. Capture a candidate link at completion only, require the verified customer's own receipt for publication, and do not backfill. The revised approval keeps performer confirmation independent for operations. Both proofs remain mandatory for retention analytics and rebooking reminders. The historical and guest limitations remain.

## Verified version inventory

From pom.xml, the resolved Surefire classpath and frontend package-lock.json at the Phase 06 baseline. Java 21, Spring Boot 4.2.0, Spring Security and OAuth2 JOSE 7.2.0, Hibernate 7.4.15.Final, Flyway 12.11.0, PostgreSQL JDBC 42.7.14, Lettuce 7.8.0.RELEASE and springdoc 3.2.1. Local test services used PostgreSQL 17.12 and 18.7 and Redis 7.4.12. React 19.3.1, React Router DOM 7.18.7, Vite 8.1.7, Tailwind 4.3.5, TanStack React Query 5.108.7 and Vitest 5.1.2. Existing payment and media adapters remain in process. No new hosted service or broker.

## Implementation outcome

The approved decisions above supersede the original role and identity blockers. ReviewService and V19 bind confirmations to the completion candidate. ReviewDiscussion recognizes active ADMIN, and a gated MediaLibrary preview is available to that role while a report is open or a review is hidden or removed. New code lives in the existing operations and shop packages and uses the existing React API client. See the database, API and coverage reports for implementation and evidence boundaries.
