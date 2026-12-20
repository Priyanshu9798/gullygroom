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
