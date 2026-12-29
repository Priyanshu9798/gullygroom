# BE.7 uncertain financial email REVIEW procedure

**Status: prepared operator procedure, not exercised.** It applies only to financial `booking_inbox` email and `settlement_digest` email whose delivery is `REVIEW`. REVIEW means the provider may have accepted the message. It is neither proof of acceptance nor proof of failure. The in-app notification or digest record is separate from email delivery. No public or administrator resend/release endpoint is approved.

## Detection and containment

1. Use the protected administrator monitoring counts and oldest ages for financial email and settlement digest REVIEW. Open an internal incident when the locally agreed queue threshold or an operator review finds a REVIEW row. Hosted threshold, paging and alert delivery are still unverified.
2. Freeze automatic email retry for that row: confirm `delivery='REVIEW'`. Do not change it to PENDING, delete it, reset `attempts`, or invoke the sender manually. Do not operate on booking, payment, refund or settlement state as an email recovery shortcut.
3. Record the internal incident identifier, table, row ID, event/occurrence or digest day, `delivery_reason`, attempts, accepted timestamp if any, and provider message ID if present. Limit access to authorized operators. Do not copy full recipient addresses, message bodies, tokens or financial details into broad logs or tickets.

## Reconcile the provider outcome

4. Recheck current recipient authority and current financial state before any communication decision. A changed role, ownership, refund, dispute or settlement state can make an old email misleading. For `RECONCILIATION_MISSING_SETTLEMENT`, the incident must still be OPEN and unblocked; a resolved incident, pending refund or open dispute suppresses new alert email.
5. If a provider message ID exists, check the provider's authorized delivery record by that ID. If absent, use the approved provider console or support workflow with a narrow time window and recipient/event identity. The current EmailSender contract does not establish a provider idempotency key or a universal lookup API. Never infer rejection merely because the application did not store an acknowledgement.
6. Record the provider's authoritative result and evidence source. **Accepted or delivered:** do not resend; document the application acknowledgement gap. **Definitively rejected before acceptance:** document rejection and recheck current content/recipient before proposing a new communication. **Unknown or conflicting:** keep REVIEW and escalate. A provider dashboard entry alone may prove acceptance but not human receipt.

## Closure and escalation

7. An authorized operator records the decision, reviewer, time, provider evidence and affected row ID in the internal incident record. There is no approved application state transition or release API for REVIEW. Any later resend mechanism needs an explicit idempotency and audit design, permission decision, provider-contract evidence and tests before implementation.
8. For time-sensitive customer or owner information, use the existing authenticated in-app state as the source of truth. If a separate manual communication is required, follow the organization's approved support process and avoid claiming a payment, refund or settlement outcome that the current stored state does not establish.
9. Measure REVIEW age, recurring provider exceptions, retries, fanout volume and quota before enabling hosted alerting or changing thresholds. Preserve provider and database evidence for fault-injection testing on the isolated second laptop.

## Acceptance still required

Test accepted-before-acknowledgement crash, provider timeout, explicit rejection, lease expiry and restart for both financial inbox and digest. Confirm no automatic resend from REVIEW, current-role suppression and no false financial success copy. Validate provider-specific lookup and a separately approved operator release workflow before any REVIEW row is sent again. This procedure is preparation only; no provider reconciliation has occurred.
