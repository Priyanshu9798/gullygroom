# Booking architecture

The operations module owns this transaction boundary. Visits exposes the HTTP contract and coordinates reservation writes. SalonAccess validates the JWT subject against current user and tenant data. Allocation reads ScheduleService windows, AssignmentService prices and PostgreSQL occupancy. VisitActions authorizes lifecycle commands. VisitPayments handles order/capture evidence through RazorpayGateway. VisitExpiry, RefundQueue and VisitNotifications keep durable work in PostgreSQL.

## Allocation and timing

Timestamps are instants. The slot grid starts at salon-local midnight, default Asia/Kolkata. API search is one date at a time. SPECIFIC requires a staff ID. AUTO balances the day's appointment count. ANY takes the first eligible staff and chair at a given time in stable ID and chair-number order. FASTEST ranks by earliest service finish on that date. A confirmed selection pins its staff and chair when requoted. There is no guarantee a displayed time will still be free.

A single staff member performs up to ten distinct services. Sum durations for finish and all cleanup buffers for resource release. A dated staff override replaces the weekday. The active shift and salon interval must contain the whole allocation. Breaks, approved leave, chair downtime and previous appointments remove candidates. No overnight shift support. An estimated delay blocks new offers through estimated finish plus cleanup and flags following conflicts without moving anyone.

## Write path and consistency

A customer UUID binds a retry to the original payload digest. Lock the customer and salon, expire pending holds, check limits, reprice and snapshot line items, then insert in one transaction. PostgreSQL GiST exclusions protect staff and chair over [start, release) and customers over [start, finish). A pending unique index limits each payer to one open hold. Redis throttles API calls. PostgreSQL remains authoritative across restarts.

Pending approval and payment have independent timers capped at the appointment start. Expiry scans every 30 seconds and runs on demand. Authorization and state checks run under a visit row lock. A database trigger validates changes and records transitions, reason, actor and timestamps. Staff schedule replacement is blocked when that staff member has live bookings. V11 guards overlapping approved leave and maintenance. Review salon-wide holiday and deactivation changes against the calendar separately.

## Booking lifecycle

~~~mermaid
stateDiagram-v2
 [*] --> REQUESTED : manual
 [*] --> PAY : automatic
 [*] --> CONFIRMED : owner walk-in
 REQUESTED --> PAY : approved
 REQUESTED --> DECLINED
 REQUESTED --> EXPIRED
 REQUESTED --> CANCELLED
 PAY --> CONFIRMED : verified capture
 PAY --> EXPIRED
 PAY --> CANCELLED
 CONFIRMED --> CHECKED_IN
 CONFIRMED --> NO_SHOW
 CONFIRMED --> CANCELLED
 CHECKED_IN --> IN_PROGRESS
 IN_PROGRESS --> DONE
~~~

PAY means awaiting payment and DONE means completed. Suggestions do not hold the alternate time. A customer move rechecks the current barber, amount, length and availability and keeps the old appointment on failure. Group moves require cancellation and a new group request.

## Payment and refund lifecycle

~~~mermaid
stateDiagram-v2
 [*] --> Ordered
 Ordered --> FAILED
 FAILED --> Ordered : retry same order
 Ordered --> REVIEW : inconsistent evidence
 REVIEW --> CAPTURED : verified
 Ordered --> CAPTURED
 CAPTURED --> Confirmed : live hold
 CAPTURED --> QUEUED : late or duplicate or eligible cancellation
 QUEUED --> PENDING : refund submitted
 QUEUED --> PROCESSED
 QUEUED --> REVIEW
 QUEUED --> FAILED
 PENDING --> PROCESSED
 PENDING --> FAILED
~~~

Gateway orders are unique on visits. Attempts are keyed by provider payment ID. A signed capture must match the stored order, INR, integer amount and zero refunded amount. Webhook deduplication uses the raw payload digest. Captures cannot be overwritten by stale failures. Reconciliation reads the provider order on demand. Inconsistent evidence requires review. Test refund dispatch is opt-in and uses one stable idempotency key per captured payment.

## Groups, walk-ins and events

The online primary visit identifies the payer. Up to five guest visits point to the primary through a same-salon key. Preview allocates rows in a transaction rolled back deliberately. Submission repeats allocation and checks the quote digest. Sequential guests start at the next grid boundary after cleanup. Parallel guests require independent resources. Approval, expiry, cancellation and capture propagate atomically. Attendance is individual. Only the primary customer account is a tracked customer resource. Guest names do not establish cross-salon identities.

Owners can delegate walk-in entry per active membership. That permission does not grant approval, cancellation or access to other staff agendas. Identity change or deactivation clears reception access. Walk-ins use the same grid and exclusions, bypass online notice and carry no online fee. Offline entries remain provisional in localStorage. An online event while the calendar is open retries pending rows. Review conflicts and retry or discard manually. Use private devices only.

History, attempts and refunds generate durable in-app events. Reminders are deduplicated per visit within the last hour. Optional email uses the existing EmailSender outside the booking transaction with a three-attempt cap. No SMS delivery is enabled.
