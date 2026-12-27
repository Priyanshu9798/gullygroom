# Future booking service extraction assessment

Phase 08C assessment only. Keep the current modular monolith; no service split is authorized or needed for local reliability work.

## Current boundary

`operations/Visits`, `Allocation`, `VisitActions`, `VisitExpiry`, and `VisitPayments` implement quotes, holds, state changes, expiry, orders, verification, and payment webhooks. `RefundQueue`, `VisitNotifications`, `OfferCampaigns`, `SalonOffers`, and `Retention` consume booking state. Controllers and services share `SalonAccess`, `JdbcTemplate`, the PostgreSQL schema, and Spring transactions. Booking holds lock shop rows and rely on PostgreSQL overlap and uniqueness constraints; state changes lock visit rows. The current database is the transaction and coordination boundary.

Authentication is via JWT with a live PostgreSQL refresh-session lookup. Salon and staff authorization is read from current users, shops, and staff rows. Redis supports rate limiting and SMS spending limits; booking transactions themselves use PostgreSQL. A future booking service must retain live revocation, actor identity, tenant checks, and fail-closed security decisions across its boundary.

## Coupling that limits extraction

- Booking quotes and holds directly read salon hours, staff, chairs, services, prices, and offers. These are currently owned in shared tables, without versioned internal contracts.
- Payment verification, capture journal, booking confirmation, refund creation, and offer release occur in shared database transactions. Splitting them would remove atomic commit and require idempotent messages, reconciliation, and explicit failure states.
- Expiry and notification jobs read booking and recipient tables directly. Refund and settlement eligibility also depend on booking state and payment records.
- Existing HTTP endpoints serve customers and owners directly; extracting them without a stable contract would affect callers and authorization.

## Incremental path if later approved

1. Document booking-owned data and internal service contracts inside the monolith, including tenant and actor context, availability versioning, and idempotency keys. Keep current PostgreSQL constraints and transactions.
2. Make cross-module writes explicit behind interfaces. Add durable outbox and inbox semantics only when a separately deployed consumer is actually planned. Define event order, replay, deduplication, and retention.
3. Define payment and refund reconciliation contracts before separating transactions. A booking event cannot by itself prove provider capture or refund success.
4. Move a read-only consumer first, then a narrowly scoped write path with dual-run comparison and rollback. Prove cross-service authorization, stale availability handling, independent scaling, and recovery under instance loss before moving more writes.

This is a design direction, not an implementation or an acceptance claim. Independent hosting, scaling, network security, distributed transaction behavior, and operational ownership require a separate decision and tests.

## Recovery boundary assessment (Phase 08E)

If booking later owns a separate database, define its authoritative visit, hold and state records before migration. Keep payment, refund and settlement reconciliation identifiers and an immutable audit trail across the boundary. Independent backups alone cannot produce one consistent cross-service time point: restore the identity/authorization authority first, then booking, then payment-facing consumers with outbound financial and notification workers paused. Compare provider transactions and reconcile missing post-cutoff events before enabling dispatch. A restored earlier QUEUED refund or webhook deduplication table is not proof an external action is safe to repeat.

Each service needs its own schema version, artifact digest, tested isolated restore, independent readiness/liveness and compatible rollback contract. Before cutover, specify event IDs, versioning, durable outbox/inbox, replay windows, idempotent consumers and conflict rules; otherwise cross-service recovery may duplicate or omit bookings/payments. Rotate signing keys and invalidate restored sessions under the approved recovery policy, then recheck tenant and privileged access in both services. Redis rate-limit state remains security critical, while a future public salon cache must be rebuildable and isolated from those counters. Partial outages need explicit API failure responses and queues with bounded retries; no service may silently assume another service's stale state is authoritative. This is documentation only; no additional database, broker, gateway or deployment was created.

## Phase 09A performance boundary

The local 1,000-shop assessment found the shared PostgreSQL transaction and schema still support discovery and booking reads. A synthetic customer with 1,000 historical visits produced a 50-row booking response of about 44 KB and a 71.676 ms warm p50; this is a query/response profiling candidate, not evidence that a separate booking service would help. `Visits`, `Allocation` and `BookingReadiness` still read salon schedules, staff, chairs, services and prices directly, while payment, refund and settlement state shares the same transaction and ledger. Keep optimized rated discovery inside the monolith. If extraction is approved later, identify service-owned read models and measure cross-service calls and consistency costs before replacing local joins. Preserve live auth checks, tenant scope, overlap constraints, financial idempotency and recovery ordering.

## Phase 09B.1 public cache boundary

The owner selected React Query and optimized PostgreSQL as the Phase 09B architecture after the [cache feasibility assessment](phase-09b1-cache-feasibility.md). A future cache would need separate approval and may contain only versioned public salon discovery projections, with authoritative visibility checks and race-safe invalidation across backend instances. Booking quotes, final availability, holds, customer history, live sessions, authorization, payments, refunds and settlements remain service-owned authoritative reads. If booking is extracted later, do not make its acceptance depend on discovery cache availability or stale public prices; define explicit versioned catalog inputs and measure cross-service latency and recovery effects before introducing that dependency.

## Phase 09C frontend API boundary

The customer frontend still uses one public API client for booking and other workspace calls. The auth-form route split does not change that contract. If booking is separated later, preserve the existing public API path and actor/session semantics through a stable routing boundary; identify booking-owned calls explicitly before any gateway or deployment decision. Do not let client-side query reuse stand in for live availability, price, tenant or session validation. No extraction or API routing change occurred in Phase 09C.

## Phase 09D media boundary

The media library and verification-document controllers use their own PostgreSQL metadata and provider adapters; booking operations should not depend on image transformation or media delivery success. Cloudinary public-photo URLs and encrypted Stratus private-document bytes must retain actor, tenant, visibility and recovery controls if any booking extraction is later approved. The Phase 09D local assessment found no measured performance case for a separate media service, message broker or gateway. Reconcile provider objects and versions with database metadata after restore before restarting cleanup; do not infer external object state from booking events.

## Phase 09E.2 resource boundary

The [infrastructure assessment](phase-09e2-jvm-infrastructure-performance.md) found production Hikari max 15 per backend instance, so one/two/three instances have potential pool maxima of 15/30/45 before administration, migration or a future booking-service pool. These are limits, not observed active connections. A separately hosted booking service would also need its own JVM/native memory, HTTP/client connections, health checks and worker ownership; Catalyst and Neon account-specific capacity is unknown. No measured CPU, heap, GC, cold-start, database wait or network result supports extraction for performance. Keep booking expiry, live session checks, tenant scope, authoritative availability, booking locks and financial REVIEW/reconciliation semantics with the current monolith until a separately approved split proves connection headroom, atomicity/recovery replacement and bounded cross-service latency.
