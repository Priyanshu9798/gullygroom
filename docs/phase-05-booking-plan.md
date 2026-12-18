# Phase 05 implementation checklist

Checkpoint 194590c in gg-booking builds on the staff workspace. The Spring application uses JWT subjects, SalonAccess, tenant keys, ProblemDetail and transaction-scoped JDBC. V1–3 provide users and salon hours. V4–5 provide assignments, shifts and employment. V6 protects half-open visit intervals using GiST and a partial pending index. Keep those constraints, PAY and DONE. Use additive migrations and the existing HTTP client. Preserve mock-mode routing.

Visits currently duplicates allocation in the form, accepts one service, trusts an unbound retry UUID, calculates a percentage, lacks signed callbacks and lists only owners and customers. Two unit tests exercise deposit arithmetic and captured fields. Existing operations integration tests cover calendar inputs, not a booking race. Avoid external I/O in tests.

- [x] 1 Audit endpoints, data, tests and architecture.
- [x] 2 Snapshot service items, enforce lifecycle, history and restart-safe expiry. Verify Flyway with PostgreSQL.
- [x] 3 Reuse operational eligibility, rank eligible pairs and generate bounded slots. Test boundaries.
- [x] 4 Requote locked holds, bind retries and display fee breakdown and slots. Build React.
- [x] 5 Restrict approval and attendance by owner and assignment. Verify transition rules.
- [x] 6 Separate test gateway, verify raw signatures and reconcile captured attempts. Test with mocks.
- [ ] 7 Revalidate moves atomically and queue refunds. Test failure paths.
- [ ] 8 Reserve participant resources atomically under one payer. Verify rollback.
- [ ] 9 Use the same allocator for local walk-ins, offline retry and delays. Check overlaps.
- [ ] 10 Deliver durable in-app events, reminders and role views. Verify rendering.
- [ ] 11 Exercise real PostgreSQL contention, cross-account isolation and payment replay.
- [ ] 12 Run clean suites and document contracts, limitations and deferred sandbox steps.

Keep all checkpoints local. No hosted database, external payments, manual end-to-end testing or deployment.
