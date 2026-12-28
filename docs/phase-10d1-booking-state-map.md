# Phase 10D.1 booking and payment state map

The backend is authoritative. Source: `phase-05-booking-architecture.md`, `Visits.java`, `VisitActions.java`, `VisitPayments.java`, `RefundQueue.java`.

```mermaid
stateDiagram-v2
  [*] --> REQUESTED: manual approval online request
  [*] --> PAY: instant online hold
  [*] --> CONFIRMED: owner walk-in
  REQUESTED --> PAY: owner approves
  REQUESTED --> DECLINED: owner declines
  REQUESTED --> CANCELLED: eligible cancellation
  REQUESTED --> EXPIRED: deadline
  PAY --> CONFIRMED: server verifies capture
  PAY --> CANCELLED: eligible cancellation
  PAY --> EXPIRED: deadline
  CONFIRMED --> CHECKED_IN: check-in
  CONFIRMED --> CANCELLED: eligible cancellation
  CONFIRMED --> NO_SHOW: owner marks no-show
  CHECKED_IN --> IN_PROGRESS: start
  IN_PROGRESS --> DONE: finish
```

REQUESTED means waiting for salon approval, not confirmed. PAY means approved or instant hold awaiting payment. CONFIRMED requires verified capture for online booking. EXPIRED is server determined. Reschedule rechecks price/allocation and preserves the old visit on failure. Owner proposals do not reserve new slots. Group children follow primary approval/cancellation/expiry/capture; group rescheduling is unsupported.

Payment states include order created, failed, inconsistent evidence under REVIEW, verified CAPTURED and refund QUEUED/PENDING/PROCESSED/FAILED/REVIEW. These financial states must be translated to customer-safe language only when returned for that visit. A checkout callback alone is not confirmation. Unknown outcome means offer “Check payment”/status, never an automatic second charge. A captured payment after expiry requires reconciliation/refund handling, not “confirmed.” Refund REVIEW requires operator reconciliation before another provider POST under Phase 08C policy.
