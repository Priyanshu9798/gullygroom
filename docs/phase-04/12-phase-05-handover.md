# Phase 05 booking handover

Reuse the [eligibility rules](07-scheduling-architecture.md) and [API contracts](04-api-contracts.md). A directory listing describes configuration. Eligibility describes a single read snapshot. Neither reserves capacity.

1. Define booking states, cancellation rules and idempotency keys before accepting writes.
2. Resolve the salon, active assignment and effective INR price, duration and buffer server-side. Snapshot those terms and the salon timezone on the booking.
3. Recheck staff and chair availability inside the write transaction. Protect both resources from overlap through cleanup using database constraints or consistent locking. Coordinate schedule, maintenance and leave changes with existing appointments.
4. Test simultaneous requests, retries, expired holds, timezone boundaries, cross-salon IDs and cancellation releasing capacity. Exercise real mail in an authorized environment before relying on notifications.

Booking, payment and reservation workflows remain outside Phase 04.
