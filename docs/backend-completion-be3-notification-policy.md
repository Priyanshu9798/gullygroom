# BE.3 notification policy — implemented subset

`booking_event` remains the authoritative PostgreSQL trigger writer for supported booking state and refund outcomes. It inserts within the business transaction, so rollback also rolls back the inbox row. The existing unique `(recipient, visit, event, occurrence)` key and worker lease/retry mechanism remain. `BookingNotificationPolicy` validates each delayed external send against current identity and relationship. `BookingEmailTemplates` supplies distinct copy for each existing event, and `GullyGroomEmailTemplates` provides a shared responsive email layout. These classes do **not** create new event types or send promotional mail.

| Audience | Current eligibility for email/inbox | Action destination |
| --- | --- | --- |
| CUSTOMER | Current active CUSTOMER and exact visit/group customer | Own booking |
| OWNER | Current active OWNER and current shop owner | Owner booking |
| STAFF | Current active STAFF/OWNER, active shop membership, current visit assignment | Staff booking |
| PREVIOUS | Current active STAFF/OWNER, active membership in the shop, reassignment event only | Staff dashboard without visit details |
| RECEPTION | Current active STAFF/OWNER, active reception membership in the shop, actor of an offline/walk-in confirmation | Staff dashboard without visit details |
| ADMIN | No existing booking audience; unknown audiences fail closed | None |

`REMINDER` additionally requires the existing reminder preference, future confirmed visit and non-obsolete row; `PAYMENT_REQUIRED` requires current PAY state. Security and account emails are separate existing flows and are never governed by optional booking reminders. `REVIEW`/`REBOOK` remain opt-in in-app prompts; `HISTORY` remains in-app history. No promotional preference is added: marketing consent, unsubscribe contract and any schema/API change require approval in BE.4. No account security communication can be suppressed by a future promotional preference.

**Event boundaries:** REQUESTED copy says pending; APPROVED says request approval; PAY says payment required; only CONFIRMED copy says confirmed. Financial success still depends on existing authoritative transitions, never a browser callback. REFUND_PROCESSED/FAILED copy only reflects already-emitted states. No new refund REVIEW, settlement, dispute or offer fan-out is introduced. Full event-to-template mapping is in `backend-completion-be3-event-coverage.csv`. Runtime and performance validation remain pending.
