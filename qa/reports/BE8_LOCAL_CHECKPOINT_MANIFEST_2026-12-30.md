# BE.8 local checkpoint manifest, 30 December 2026

Branch: `verification/be8-local-acceptance`. Baseline HEAD before this checkpoint: `96ffb0ab93f12321584622e73c947069251dbc7b`.

This checkpoint records verified local corrections and sanitized evidence. BE.8 remains incomplete: the 219-route API acceptance matrix and 32 production blockers are open. No historical Flyway migration is changed. No push, merge or deployment is authorized by this manifest.

## Exact candidate inventory (27 files)

1. `docs/backend-completion-api-inventory.csv`
2. `docs/gullygroom-master-outstanding-work.csv`
3. `docs/gullygroom-master-outstanding-work.md`
4. `gullygroom_backend/src/main/java/com/gullygroom/operations/BookingOptions.java`
5. `gullygroom_backend/src/main/java/com/gullygroom/operations/CancellationPolicyService.java`
6. `gullygroom_backend/src/main/java/com/gullygroom/operations/InvitationService.java`
7. `gullygroom_backend/src/main/java/com/gullygroom/operations/SalonAccess.java`
8. `gullygroom_backend/src/main/java/com/gullygroom/operations/TeamService.java`
9. `gullygroom_backend/src/test/browser/api-matrix.cjs`
10. `gullygroom_backend/src/test/browser/booking.cjs`
11. `gullygroom_backend/src/test/browser/onboarding.cjs`
12. `gullygroom_backend/src/test/browser/reputation.cjs`
13. `gullygroom_backend/src/test/browser/role-sweep.cjs`
14. `gullygroom_backend/src/test/browser/route-sweep.cjs`
15. `gullygroom_backend/src/test/java/com/gullygroom/operations/ApiMappingInventoryTest.java`
16. `gullygroom_backend/src/test/java/com/gullygroom/operations/BookingBrowserTest.java`
17. `gullygroom_backend/src/test/java/com/gullygroom/operations/OnboardingBrowserTest.java`
18. `gullygroom_backend/src/test/java/com/gullygroom/operations/OperationsTest.java`
19. `gullygroom_frontend/src/Visits.jsx`
20. `gullygroom_frontend/src/features/public/catalog.jsx`
21. `qa/reports/BE8_API_ACCEPTANCE_MATRIX_2026-12-30.csv`
22. `qa/reports/BE8_API_HTTP_PROBES_2026-12-30.csv`
23. `qa/reports/BE8_BROWSER_ROUTE_SWEEP_2026-12-30.csv`
24. `qa/reports/BE8_BROWSER_ROUTE_SWEEP_CLS_FIX_2026-12-30.csv`
25. `qa/reports/BE8_REGISTER_RECONCILIATION_2026-12-30.csv`
26. `qa/reports/CHECKPOINT_BE8_PROGRESS_2026-12-30.md`
27. `qa/reports/BE8_LOCAL_CHECKPOINT_MANIFEST_2026-12-30.md`

Excluded: `qa/reports/backend-failure-ledger.csv`, raw Maven and browser logs, local environment files, credentials, PostgreSQL dumps, `target/`, `dist/`, `node_modules/`, screenshots and generated browser traces. The two sanitized route CSVs deliberately preserve before and after measurements.

## Review gates

- Backend Java 21 `clean verify` with `GG_BROWSER=true`: 399 tests, 0 failures, 0 errors, 0 skips; build success.
- Customer lint, 180/180 tests and build: passed.
- Admin lint, typecheck, 155/155 tests and build: passed.
- Post-build connected booking browser sweep: 1/1 passed, 68 route/viewport observations with zero reported issues and affected mobile CLS below 0.013 on first and repeat loads.
- Worktree and staged `git diff --check`: passed (line-ending conversion warnings during staging only). Exact staged inventory matched all 27 manifest paths with no missing or extra files. Targeted scan for private-key markers, common live payment/access tokens and credential-bearing PostgreSQL URLs found zero matching candidate files. The raw failure ledger remains the only untracked path and is excluded.
