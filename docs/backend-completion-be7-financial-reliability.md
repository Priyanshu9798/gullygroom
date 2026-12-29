# BE.7 financial incident and delivery reliability

**Status: PARTIAL — source and focused tests prepared, acceptance not executed.** The current laptop has insufficient free RAM and Codex cannot access Docker. No BE.7 build, Flyway run, test method, local HTTP journey or provider call has run. BE.6 remains PARTIAL: V57 and its 17 prepared test methods are unexecuted. Android/mobile work is deferred.

## Approved behavior and prepared source

- V58 adds one durable `MISSING_SETTLEMENT` incident per visit and REVIEW states for financial booking email and owner settlement digest delivery. It leaves settlement, booking, payment and refund state tables unchanged.
- The scheduled detector opens an incident after the latest recorded DONE transition has lasted 15 minutes, when the visit is still FULL_ONLINE/DONE, the current payment is recorded CAPTURED, the stored salon amount is positive, no settlement row exists, and no pending refund or open dispute blocks reconciliation. Unique visit identity and conflict handling prevent duplicate incidents. Detection and administrator fanout are bounded separately to 100 rows per poll.
- The administrator alert fanout uses current active ADMIN role, verified email, active allowlist and enabled MFA. It creates durable inbox rows with stable incident occurrence keys. It performs no provider or financial mutation.
- An incident remains OPEN if a refund or dispute later blocks reconciliation. New email is suppressed by a current-state delivery check while blocked. Existing incident history remains visible for administrator audit.
- The existing fresh-MFA `POST /api/v1/admin/finance/settlements/reconcile` remains the only reconciliation insertion path. `POST /api/v1/admin/finance/reconciliation/incidents/{id}/resolve` requires fresh MFA and a matching stored settlement row, and records the resolving actor and time. `GET /api/v1/admin/finance/reconciliation/incidents` is a bounded administrator read.
- Financial inbox and digest mail with an expired SENDING lease or an exception from the email sender move to durable REVIEW. They are not automatically resent. Explicitly rejected sends retain bounded retry. REVIEW release requires provider/operator reconciliation and an approved procedure; no release endpoint or blind retry is prepared.
- Protected administrator monitoring prepares counts and oldest ages for OPEN incidents and PENDING/REVIEW financial mail. No new public metrics or high-cardinality labels are exposed.

## Source review findings

V58 follows V57: `booking_inbox` was created by V14, `settlement_digest` by V57, and both have the named delivery checks replaced by V58. Existing PENDING/SENDING/ACCEPTED/FAILED/SKIPPED rows remain legal; V58 adds nullable delivery reasons and an empty incident table. The incident payment now references the existing `visit_attempts(payment)` primary key. Fresh and populated upgrade migration execution is still required. The reviewed fanout had omitted `i.status='OPEN'`; this was corrected. Fanout and delivery now recheck current FULL_ONLINE/DONE, positive salon amount, captured payment, no settlement, no pending refund and no open dispute. The monitor's existing unit test gained mocks/assertions for the new queries. Concurrency and query plan behavior remain unverified.

The administrator finance UI currently shows aggregate reconciliation and first-page exception notifications. The approved roadmap explicitly calls for administrator inbox pagination under BE.6 but does **not** explicitly require a dedicated reconciliation incident UI under BE.7. A usable incident list, blocked-state explanation and verified-resolution control remain an outstanding operational UX proposal. No new UI was implemented or approved here.

The [uncertain-delivery runbook](backend-completion-be7-email-review-runbook.md) preserves REVIEW until provider/operator reconciliation. It does not authorize a resend or add a release endpoint.

## Limits and risks

V58 SQL, the detector query, current-role fanout, MFA guard, delivery behavior and monitoring queries have not been executed. A migration failure could block startup. Provider acceptance followed by worker interruption can still produce an uncertain outcome, but the next lease scan should preserve it in REVIEW. The provider's acceptance/lookup contract and safe release procedure are not yet established. No administrator UI for incident review is prepared. Monitoring counts are application database observations; hosted alert delivery and quota capacity remain unverified. Stale-state changes between eligibility read and provider delivery require fault-injection evidence. The new integration methods are unexecuted; actual full server HTTP, provider crash-gap and migration-upgrade tests still require implementation and execution. No claim of BE.7 completion or production readiness follows from source inspection.

## Acceptance on a capable isolated machine

Apply V52–V58 in order to disposable PostgreSQL with existing-row upgrade fixtures. Run the written methods and implement/run the still-missing cases in [the BE.7 ledger](backend-completion-be7-prepared-tests.csv). Verify duplicate/concurrent scans, 15-minute latest-DONE grace, current financial eligibility, blocked OPEN incidents, all eligible administrator recipients, Customer A/B and Owner A/B denial, STAFF denial, fresh-MFA resolve, same-payment row verification, actor audit, monitoring counts, explicit rejection versus unknown outcome, lease expiry and restart behavior. Use synthetic accounts, mocked financial providers and capture-only email. Measure query plans, queue age and fanout before any provider-email enablement. Keep hosted financial acceptance, incident alert routing, provider delivery reconciliation and operator REVIEW release separate.

The [second-laptop handoff](backend-completion-second-laptop-handoff.md) contains the resource gate. The master register remains at **62 unresolved entries and 33 production blockers**.
