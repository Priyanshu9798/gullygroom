# BE.8 local acceptance continuation, 30 December 2026

Branch: `verification/be8-local-acceptance`. Existing local corrections were preserved. No merge, push or deployment occurred.

## Executed evidence

- Reviewed the 29 December QA checkpoint, failure ledger, master register, working diff and V59. V59 replaces the V54 trigger function without changing old migrations; `to_jsonb(new)` makes its salon-only and platform-only field reads valid in the shared trigger. Fresh Testcontainers databases applied all 59 migrations. The isolated QA PostgreSQL upgrade applied V59 over its existing V58 schema successfully.
- Fixed the `Phase09aPerformanceTest` mapper variable scope. The performance method passed in the full backend suite.
- Ran complete backend `clean verify` on Java 21 with Testcontainers PostgreSQL 17.12, Redis 7.4.12 and `REDIS_PORT=6381` for tests that use the isolated QA Redis: **397 tests, 0 failures, 0 errors, 2 skips; BUILD SUCCESS**. The first full run without `REDIS_PORT` failed public reads with 503 because the test profile defaulted to localhost:6379. The next full run had four shared-fixture failures in `OperationsTest`; its worker and reconciliation assertions were corrected and four focused methods passed before the final clean verify.
- Customer tests: **180/180 passed** on the final full run. One routing assertion failed in an earlier run, passed focused (16/16), then passed the full rerun. Customer lint and production build passed.
- Admin tests: **155/155 passed**. Admin lint, typecheck and production build passed.
- Checkpoint review tightened the dispute role-denial assertion and visit-scoped settlement deduplication assertions after the full run. Targeted rerun passed **22/22** (`BookingNotificationPolicyTest` 21 and the settlement reconciliation method 1). The earlier complete 397-test clean verify remains the full-suite baseline; the two later assertion additions have targeted evidence.
- Started the packaged backend on port 8081 against isolated PostgreSQL 5434 and Redis 6381, with development profile, local test keys, email disabled and refund dispatch disabled. V59 upgraded the QA database and health reported 200. Actual loopback GET responses: `/actuator/health` 200, `/api/v1/status` 200, `/api/v1/shops?size=1` 200, `/api/v1/users/me` 401, `/api/v1/owner/shops` 401, `/api/v1/admin/infrastructure` 401. The attempted `/api/v1/admin/financial/reconciliation/incidents` returned 401, but that is not the controller route; the route is under `/api/v1/admin/finance`. The JVM was stopped after the probes.

## Open acceptance

- Connected authenticated Customer A/B, Owner A/B, STAFF and allowlisted MFA ADMIN journeys were not executed. The anonymous HTTP probes establish startup and a small public/unauthenticated slice only. No cross-tenant or current-role revocation claim follows from them.
- The 205-route live HTTP matrix, provider crash-gap cases, hosted gates, browser/accessibility/performance checks, CI and recovery gates remain open. MockMvc and Testcontainers coverage is recorded separately from actual server HTTP coverage.
- The two backend skips are `BookingBrowserTest.browser` and `OnboardingBrowserTest.registrationToConfirmation(Path)`. Both are conditional on the `GG_BROWSER` environment variable, which was unset. They are browser acceptance gaps, not passing backend methods. No master-register item or production blocker is closed by this checkpoint.
