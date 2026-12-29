# BE.7 financial incident and delivery reliability scope

Status: SOURCE PREPARED, LOCAL ACCEPTANCE BLOCKED. BE.6 V57, 17 prepared methods, builds and connected journeys are NOT EXECUTED. BE.7 V58, worker, APIs and tests have not run. No financial action or provider call has been run. Native Android work is deferred.

Approved decisions: use a per-visit missing-settlement incident for an eligible FULL_ONLINE/DONE/captured/positive-salon-amount visit without a pending refund or open dispute, after 15 minutes in DONE; use the existing fresh-MFA reconciliation action and close an incident only after an authoritative settlement row is rechecked; move uncertain financial inbox and settlement digest email outcomes to durable REVIEW for operator/provider reconciliation. If a refund or dispute later blocks reconciliation, retain the incident OPEN and suppress new alert email while blocked.

## Source evidence

- `SettlementAdminController.reconciliation` returns aggregate counts; its fresh-MFA `settlements/reconcile` action inserts eligible settlement rows with `ON CONFLICT DO NOTHING` and keeps payout execution disabled. It does not persist mismatch incidents.
- `AdminInfrastructureController.status` reports payment REVIEW, failed settlements and refund REVIEW count and oldest age. It is a read-only administrator endpoint, not a delivered alert.
- `RefundQueue.dispatch` commits a REVIEW claim before the provider POST; uncertain provider outcomes cannot be blindly retried.
- `booking_inbox` and `settlement_digest` have durable identities, delivery states and leases. `VisitNotifications` and `SettlementDigestWorker` currently retry some uncertain email outcomes, so provider acceptance followed by a crash or timeout can duplicate an email.
- `InvitationEmailOutbox` already uses a REVIEW state for uncertain email outcomes; its different short-lived OTP rules do not automatically transfer to financial mail.

## Prepared source work

1. V58 prepares per-visit incidents and REVIEW delivery states. The worker detects eligible DONE visits after a 15-minute grace, using recorded DONE history and a unique visit key. It creates at most 100 incidents and 100 missing administrator inbox rows per poll. These are prepared source paths, not executed evidence.
2. Fan-out checks current ADMIN role, active account, active allowlist and enabled MFA. The administrator incident list is bounded, and incident resolution requires fresh MFA plus a same-payment settlement row, recording the actor and time. Do not expose customer, shop or provider identifiers in metrics labels or broad logs.
3. Keep the existing settlement reconciliation action guarded by fresh MFA. A BE.7 recovery workflow must recheck stored financial state before closing an incident. It must not execute transfers, refund POSTs or alter provider outcomes.
4. The protected monitoring endpoint prepares open incident and pending/REVIEW email counts and oldest ages. Stalled-claim metrics remain unimplemented; worker lease expiry routes uncertain financial messages to REVIEW. Counts are read-only and have no high-cardinality labels.
5. Financial inbox and digest runtime exceptions or expired SENDING leases move to REVIEW. Explicit provider rejection retains bounded retry. A REVIEW row has no automatic resend; operator/provider reconciliation and a separately approved resend procedure remain required. No booking, refund or settlement state transition changes.
6. Prepare focused migration, concurrency, authorization, stale-state, crash-gap and capture-only email tests. Record named methods and zero executions until the second-laptop gate passes.

## Risks and acceptance

False mismatch incidents can mislead operators; missing incidents can hide financial gaps. Email REVIEW can delay customer or owner communication. Migration errors can block startup. Every new operator action must preserve current financial authority and require fresh MFA. Acceptance requires disposable PostgreSQL through V57 and the next migration, Redis where required, mocked providers, synthetic actors, concurrent worker/restart tests, local HTTP authorization tests, sanitized monitoring checks and provider-delivery classification. Hosted routing, quotas and production alert delivery remain separate gates.

The master register remains at 62 unresolved entries and 33 production blockers. BE.6 and BE.7 must remain incomplete without executed acceptance evidence.
