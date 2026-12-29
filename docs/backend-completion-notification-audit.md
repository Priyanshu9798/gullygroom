# BE.2 notification architecture and gaps

**Evidence boundary:** source review on 28 December 2026; no running server, provider send or new test execution. See the [event matrix](backend-completion-notification-event-matrix.csv) for current versus proposed behavior.

## Current path

`V14__recipient_inbox.sql` creates `booking_inbox`, `booking_preferences`, and the `booking_event` trigger for visit, attempt and refund changes. The record and business state change share the database transaction. `(recipient, visit, event, occurrence)` provides inbox deduplication. `BookingInbox` scopes read/unread to the authenticated recipient. `VisitNotifications` runs once per minute, leases at most 20 rows and, if `BOOKING_EMAIL_ENABLED=true` (default false), sends reminder/booking email with up to three attempts and backoff. It skips inactive or unverified recipients. `Retention` adds opted-in review/rebook inbox prompts; these are not email sends. Account verification, reset and invitation email use separate synchronous sender calls. SMS covers existing account/mobile flows, not a general booking-notification channel.

## Confirmed gaps and risks

* `VisitNotifications.deliver` verifies an active owner relationship or staff membership for `OWNER` and `STAFF`, but does not verify current user role. A role-changed former staff member with an active membership can remain eligible for a staff email. `PREVIOUS` and `RECEPTION` audiences have no equivalent role/membership eligibility test at delivery. This is a source-visible security gap; reproduce with negative role-transition/reassignment tests, then align delivery with `SalonAccess` current STAFF/OWNER rule. Inspect retained inbox visibility before deciding whether to revoke historical messages.
* Booking emails use one generic title/message body rather than role-specific templates. Financial events cover only selected transitions; there is no complete payment, refund, settlement or dispute notification policy.
* No promotional preference or fan-out hook exists for favourite-salon or administrator offers. Existing `booking_preferences` concerns booking/retention messages, not marketing consent.
* Account mail senders are called within transactions in `VerificationChallengeService` and `AuthService`. Provider latency or failure can affect transaction duration; a provider accepted message followed by rollback may reference unusable state. Test before selecting a transactional outbox change.
* Delivery records expose state to operators through database data, but customer-facing delivery status and complete dead-letter/alert handling are not established. A crash after email provider acceptance and before local success update can send the same email twice. Exactly-once external delivery is not established.
* Scheduled jobs and bounded email batches exist; comprehensive worker lag, queue age, failure-rate metrics, alerts, retention and multi-instance behavior need evidence. Security Redis should not be repurposed for promotional fan-out.

## Resource illustration, not measured traffic

At one promotional email per opted-in customer, 100/1,000/10,000 eligible recipients imply 100/1,000/10,000 queue records and sends. A 20-row/minute worker would need a theoretical minimum of 5/50/500 minutes, before provider latency, retries, normal traffic, preference checks and expiry. This is a capacity illustration, not a delivery forecast. Batch size, quota, cost and provider contract need measurement before approval.

**Next design gate:** decide recipient/consent policy and scope, template contract, provider delivery semantics and alert ownership before implementation. Retain PostgreSQL-backed durable events unless measurement justifies new infrastructure. Do not send real email in audit tests.
