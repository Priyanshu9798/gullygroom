# Checkpoint BE.8 local acceptance progress

- Worktree: `C:\Users\shyam\Downloads\gullygroom-checkpoint-pv2-pv7`
- Branch: `verification/be8-local-acceptance`
- Baseline commit: `4d2a5a5004266f3a5a585ef4a83161f60a237f0e`
- Java: Temurin 21.0.13.1
- Maven: wrapper 3.9.11
- Docker: Engine 29.10.2, isolated PostgreSQL/Redis containers on ports 5434/6381

The old `main` checkout and QA reports were preserved separately. The old
photo-ingestion patch was verified in the preserved `tracked-local.patch`.

The checkpoint initially could not compile on Java 21. Minimal local
corrections converted malformed SQL text blocks to ordinary strings,
passed the row map into booking email copy selection, and repaired test
compilation issues.

The photo-ingestion defect was reproduced: an immediate request after the
timeout test received `PHOTO_PROCESSOR_BUSY`. The implementation now
destroys a live decoder, performs a bounded one-second synchronous wait,
releases only after exit or asynchronous cleanup registration, and preserves
the one-slot concurrency limit. Focused timeout/concurrency tests passed 2/2.

The complete backend `clean verify` executed 397 tests: 15 failures,
21 errors and 2 skips. Frontend customer tests reported 176 passes and
4 failures; the customer build passed. Admin tests reported 155 passes,
typecheck/build passed, and lint remains blocked by existing formatting
errors. No master register entry was closed.

## Current scans

- Trivy filesystem scan: 0 critical/high dependency findings across backend,
  customer and admin manifests; 0 secret findings.
- Gitleaks history: 1 finding, the same synthetic private-key placeholder
  detected in the prior old-branch scan.

## Failure triage update

- Preserved Surefire XML/TXT reports and Git diff before further rebuilds.
- Fresh Java 21 PostgreSQL migration evidence: V58 applied successfully,
  `flyway_schema_history` contains 58 successful entries.
- Redis on QA port 6381 responded `PONG`; backend status was UP on the QA
  PostgreSQL 5434 / Redis 6381 configuration.
- Focused fixes now pass:
  - `GlobalExceptionHandlerTest`: 6/6
  - `BookingNotificationPolicyTest`: 21/21
  - `PhotoIngestion` timeout/concurrency: 2/2
  - `OperationsTest.reassignmentDoesNotGrantPreviousStaffAccess`: 1/1
- Admin lint, typecheck, 155 tests and production build pass.
- Customer lint and production build pass.
- Customer tests improved from 176/180 to 177/180. The three remaining
  discovery tests are fixture/asynchronous contract failures:
  `filters drafts and tolerates missing public fields`,
  `shows empty discovery after a successful empty response`, and
  `uses supported API parameters and preserves URL state while resetting
  pagination`.
- Complete backend clean verify has not been rerun after the focused fixes;
  the prior full run remains 397 tests with 15 failures, 21 errors and
  2 skips. No outstanding entry was closed.
