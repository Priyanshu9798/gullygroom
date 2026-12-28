# Phase 10D.1 payment and status UX

Financial flow remains unchanged. Source: `Visits.jsx`, `VisitPayments.java`, `VisitActions.java`, `RefundQueue.java`, Phase 07 and 08C reports.

| State | Customer-safe heading | Action |
| --- | --- | --- |
| REQUESTED | Appointment requested; salon decision pending | View appointment; wait for decision until server deadline |
| PAY | Payment required to complete booking | Review authoritative online amount; open Razorpay checkout |
| order/check-out opening | Opening secure checkout | Disable duplicate submit; show recoverable loading |
| checkout dismissed/failed | Payment not confirmed | View appointment; check payment status before another attempt |
| verify delayed/unknown | Checking payment | Use existing sync/status action; do not claim success or automatically retry charge |
| CONFIRMED | Appointment confirmed | View booking details and applicable cancellation policy |
| EXPIRED/DECLINED | Appointment unavailable | Explore salon/reselect slot; do not silently recreate hold |
| CANCELLED | Appointment cancelled | Show returned refund state if applicable |
| refund QUEUED/PENDING/REVIEW | Refund being processed/under review | Show status only; no instant-refund promise |
| refund PROCESSED/FAILED | Refund completed or needs assistance | Show server state and support path |

The browser does not collect card data. A server-verified capture is required for CONFIRMED. The idempotent order/hold behavior and webhook reconciliation stay intact. Deadline countdown is informational and must derive from server timestamp. A late capture requires reconciliation; do not display a successful appointment when the hold expired. The current “Test checkout” wording reflects current test-mode UI and is not a production guarantee. Financial copy and any policy text require verification against live response fields and approved terms before implementation.
