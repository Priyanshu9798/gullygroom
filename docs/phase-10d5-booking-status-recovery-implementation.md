# Phase 10D.5 appointment status and recovery

Customer appointment rows now use distinct headings for REQUESTED, PAY, CONFIRMED, EXPIRED, DECLINED, CANCELLED, CHECKED_IN, IN_PROGRESS, DONE and NO_SHOW. The existing server state, deadline, refund field and eligible actions remain below the heading. REQUESTED is awaiting salon approval; PAY requires payment; only CONFIRMED claims confirmation. Existing cancel/reschedule, owner proposal, payment sync and refund status behavior remain. No new mutation or transition was introduced.

The existing 409 path clears returned slots and quote and moves the wizard to scheduling. Network and authorization messages remain. Payment dismissed/failed/uncertain outcomes continue to use the existing check-status recovery. Browser refresh cannot restore a transient quote and requires reselection. Actual cancellation policy details are not returned by the current customer booking options response, so this phase does not invent customer-facing policy text. Accurate policy disclosure needs a separately approved contract/content decision.

Synthetic presentation checks assert distinct customer status headings and verify that a checkout callback with `received: false` leaves PAY visible, reports pending capture and does not automatically create another order. These checks do not exercise real Razorpay or a connected backend.
