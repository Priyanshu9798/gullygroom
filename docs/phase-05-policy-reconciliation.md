# Phase 05 — Proposed booking policy reconciliation

**Local proposal only. Persistent use requires approval.** The conflict is real even for defaults. V3 shop_policies describes 30 minutes and 30 days. V7 shops defaults to 20 minutes and 14 days. V3 also advertises payment and cancellation options that the actual booking workflow does not implement. Neither table contains enough evidence to infer a particular owner's intent.

## Cutover

V18__effective_booking_policy.sql adds booking_revision, cleanup_floor, allow_walk and allow_group to shops. No existing columns or migrations are rewritten. The compatibility defaults reproduce the existing engine at revision zero, including its service buffers, enabled walk-ins and enabled group flow. This can conflict with an owner's earlier preferences. **Review that risk before release.** An alternative is to block new bookings at conflicting salons until reconciled. This would interrupt service and has not been enabled.

Owner GET /api/v1/owner/shops/{shopId}/policies returns effective rules and a legacy summary at revision zero. Both editors display the existing runtime values. Compare the old summary and discuss differences with the owner. Require affirmative adoption before the first PUT. The dashboard exposes the full rule set. Settings changes a subset while preserving the rest. A policy-only save avoids unrelated salon edits. Stale revisions return a conflict. Refresh and compare before retrying. The previous POST /visits/rules/{shop} write path is retired. Upgrade the client with the API and check for other consumers before rollout.

The transaction checks ownership, locks and refreshes the shop, compares the revision and increments it on write. The legacy policy row stays intact as historical evidence. Consumers must read effective policy responses. Automatic acceptance remains an independent shop switch. Publication and resource readiness remain separate prerequisites.

| Rule | Effective behavior |
|---|---|
| Notice and advance | 0–1440 minutes and 1–90 days. Allocation applies the online lead time and shop-zone horizon. Walk-ins have no lead time, but still need a valid opening |
| Slot interval | 5, 10, 15, 20, 30 or 60 minutes |
| Cleanup | Reserve once using max(sum of selected service buffers, salon minimum). Service overrides determine duration. Owner checks and readiness incorporate the floor |
| Grace | 10–15 minutes. Reject changes with outstanding reservations. No retroactive movement of visits |
| Walk-ins and groups | Server gates new writes. Prior identical successful requests can still resolve by idempotency. A failed group request rolls back its root |
| Payment | Existing online token and salon balance workflow remains mandatory. Fixed payment flags must be true. No new pay-later or gateway bypass |
| Cancellation | Zero free-cancellation cutoff hours. Eligible visits can be cancelled before start. Existing refund processing determines actual settlement |

Slots and holds use allocation. Accepting a proposed or customer-selected time re-quotes inside the shop lock and preserves price and occupied duration. A changed floor can prevent an incompatible move. Already held terms continue through confirmation and payment. Updating a policy does not invalidate existing reservations.

## Read-only review query

Run on an approved V17+ copy before planning reconciliation. Results identify candidates for review, never automatic corrections.

~~~sql
SELECT s.id, s.notice_minutes, p.min_advance_minutes,
       s.advance_days, p.max_advance_days, s.grace_minutes, p.late_grace_minutes,
       p.cleanup_buffer_minutes, p.walk_ins_accepted, p.group_booking_accepted,
       p.online_payment_accepted, p.pay_at_salon_accepted, p.free_cancellation_hours
FROM shops AS s LEFT JOIN shop_policies AS p ON p.shop_id = s.id
WHERE p.shop_id IS NULL
   OR (s.notice_minutes, s.advance_days, s.grace_minutes)
      IS DISTINCT FROM (p.min_advance_minutes, p.max_advance_days, p.late_grace_minutes)
   OR p.cleanup_buffer_minutes <> 0 OR NOT p.walk_ins_accepted
   OR NOT p.group_booking_accepted OR NOT p.online_payment_accepted
   OR NOT p.pay_at_salon_accepted OR p.free_cancellation_hours <> 0
ORDER BY s.id;
~~~

## Compatibility and recovery

Before persistent use, confirm Flyway history and checksums, review policy differences, capture a recoverable backup and rehearse on a disposable copy. Allow for the ALTER TABLE lock. Avoid concurrent old and new writers. Rehearse a compatible rollback build that recognizes V18 and preserves enforcement. An older binary may fail Flyway validation or ignore adopted restrictions. In a rollback, pause new writes, preserve changed rules and appointment records, and use a reviewed forward correction. Never delete schema history, drop the new columns or restore a stale database over newer bookings. No persistent migration was run.

## Phase 05.17.1 release review

Verification tests in c099b4d3953348eac5f0119a604cde38a5edd6f0. No runtime changes from be76764e220da1056b9d7a23d49317397d872221.

Candidate be76764e220da1056b9d7a23d49317397d872221. Migration introduced in 76bff2a40bee3801597a6d45840ba13ffdbb9255. The complete reviewed file follows.

~~~sql
-- Revision zero retains pre-cutover allocation. Do not infer intent from legacy defaults.
alter table shops
  add booking_revision bigint not null default 0,
  add cleanup_floor int not null default 0 check(cleanup_floor between 0 and 120),
  add allow_walk boolean not null default true,
  add allow_group boolean not null default true;
~~~

The new revision is non-null. The database has no nonnegative revision constraint. The application increments it under a shop lock. PostgreSQL rejects null values for the tested flags and revision and rejects cleanup floors of −1 and 121. The default zero and update to 120 succeeded. The disposable populated V17 fixture had effective notice/window of 55/9 and legacy 75/19. Both survived V18, with revision and floor zero and both flags true. This fixture exercises conflicting policy data. It does not model production volume or DDL lock duration.

### Contract inventory from 6179b8e to be76764

All paths below are relative to /api/v1.

| Contract | Compatibility impact |
|---|---|
| POST /visits/rules/{shop} | Retired. Migrate the appointment editor to the owner policy endpoint. POST /visits/policy/{shop}/{instant} remains the separate approval switch |
| GET and PUT /owner/shops/{id}/policies | Effective values replace the legacy-table projection. PUT now needs revision, valid slotMinutes and first-save reconcile=true. Fixed unsupported flags are rejected. Include reconcile explicitly on subsequent writes too. An omitted reconciliation field in the tested PUT returned 400. Missing revision is invalid. Stale or unacknowledged adoption conflicts. Responses include revision, slotMinutes and legacy review text |
| Embedded policy on shop reads | Owner and admin projections now use effective shop fields. Public projection excludes the legacy summary. Existing nullable policy consumers must handle the effective response |
| GET, POST, PATCH and DELETE /owner/shops/{id}/holidays | Returned rows carry updated-time revision. POST creation does not need it. PATCH requires the row revision in JSON. DELETE requires a URL-encoded revision parameter. Refresh on stale data |
| GET /visits | New zero-based page, search, status and salon day filters. hasMore and grace_minutes added. Default list is 50 instead of 300. Direct visit filtering remains. Older lists can silently miss results |
| /visits/options, readiness reports and owner availability | Effective cleanup floor and groups_enabled affect offer and schedule results. /visits/walk-menu/{shop} may return an empty list by policy |
| Slot, quote, hold, group, walk and appointment actions | Changed eligibility and release times without new payload types. Server rejects disabled flows and invalid proposals, including walk-ins. Re-quote before submission |
| GET /users/lookup | New admin-only email prefix search. Minimum five characters, ten results per page. PATCH /users/{userId}/status retains its body and rejects protected accounts and invalid transitions |
| GET /users/me/sessions | Adds current based on the new JWT sid claim. Older access tokens cannot identify their current session until login or refresh. Session DELETE and logout-all are existing contracts |
| Media and authentication bodies | Existing replacement field and binary upload endpoints reused. DTO redaction changes logging only. Legacy walk-in drafts require sanitization and re-entry |

### Coordinated cutover after separate authorization

1. Review the read-only comparison, approve the reconciliation semantics and inventory older clients. Take a tested backup and retain both release artifacts. Close old tabs and reconcile legacy drafts before updating device storage.
2. Pause writes and drain old instances. Apply the reviewed version through the matching Flyway-enabled API on an approved target. Check schema history, readiness and stored values before accepting traffic.
3. Switch the frontend and backend together. Refresh cached HTML and require a new session where necessary. Prevent stale asset bundles from continuing to write. Smoke-test both editors, history beyond page one, a protected holiday, booking, session rotation and privacy before reopening.
4. On failure, keep writes paused. Prefer a forward fix or a previously rehearsed V18-aware build that preserves enforcement. A point-in-time restore to an isolated target is only viable after accounting for all intervening visits, payments, callbacks and notifications. Reconcile changes before any cutback. Do not run mixed V17/V18 writers or use Flyway repair to hide a mismatch.

### Old client evidence

Built the archived 6179b8e frontend independently using its lockfile. In an isolated Edge page the test routed only the UI assets to this old dist and left /api/ requests on the actual new local backend. The owner could authenticate and open the old dashboard. Saving a changed notice called the retired POST /api/v1/visits/rules/{shop} and returned HTTP 400. The effective revision remained 2. The old client is therefore unsafe for coordinated policy administration. This test does not establish compatibility of every old screen. In particular the old settings workflow can send separate profile and address writes before policy submission. Never assume those writes roll back together.
