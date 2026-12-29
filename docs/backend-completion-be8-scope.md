# BE.8 regression and local HTTP verification scope

**Planning only.** The [existing backend completion roadmap](backend-completion-roadmap.md) names BE.8 **Regression and HTTP verification** after BE.7. BE.8 implementation has not begun. BE.3-BE.7 source is uncommitted and acceptance remains open; this plan does not declare any previous phase complete.

## Scope and existing evidence

Use a capable isolated machine for sequential regression and actual local HTTP journeys. The source inventory lists 205 mapped methods in 37 controllers, but mappings are not runtime acceptance. Existing focused Phase 08/09 results are historical and do not establish BE.3-BE.7 migration or connected behavior. The current machine has insufficient RAM and Codex Docker named-pipe permission denied; no BE.3-BE.7 migration, build, HTTP or provider test has run here. BE.6 has 17 prepared methods, and the BE.7 ledger records written and still-missing cases.

## Proposed verification order

1. Confirm the exact branch, HEAD and reviewed uncommitted transfer; exclude Catalyst configuration, secrets, local prototypes, media assets and generated files. Preflight Java 21, Maven wrapper, Docker access, free RAM, loopback ports and absence of hosted provider variables.
2. Start disposable PostgreSQL/Redis as needed, use synthetic roles and capture-only email/SMS plus mocked Razorpay, Cloudinary and Stratus. Apply Flyway V52-V58 in order to a fresh database and a separate upgrade fixture. Stop on migration failure.
3. Run small sequential auth/session/MFA and Customer A/B, Owner A/B, STAFF and administrator isolation suites; then salon, booking availability and concurrency, finance/refund REVIEW/settlement/dispute, offer consent, invitation OTP, notification inbox/workers, private media, scheduled jobs and restore checks. Record each unique passing test method and repeated execution separately.
4. Start one local backend JVM on an available temporary port only after the migration/test gate. Exercise representative successful and denied actual HTTP routes for every role, plus the BE.7 incident list/resolve and monitoring routes. Record exact method/path/status, synthetic fixture, database side effect and provider-call count. Compare verified routes with the 205-mapping inventory; unexercised mappings remain unverified.
5. Fault-inject provider timeout, explicit rejection, worker crash/lease expiry, concurrent scan, role/ownership change, pending refund and dispute transitions. Check that no false success, unsafe resend, duplicate financial operation or tenant leak occurs. Preserve provider and database evidence without PII in broad logs.
6. Confirm graceful shutdown and resource cleanup. Reconcile test evidence into the master register one item at a time; preserve all hosted, CI, ingress, backup, alert delivery, browser and financial test-mode gates for later separately authorized acceptance.

## Dependencies and risks

The reviewed source transfer, V52-V58 migration order, adequate host memory, Docker permission, local loopback services and non-sending provider fixtures are prerequisites. Low memory, service startup failure, migration incompatibility, hidden provider calls, fixture contamination, noisy scheduled jobs and misleading MockMvc-only coverage are risks. Stop on any production URL or credential resolution. Do not run all suites in parallel or use a hosted substitute. BE.7 operator REVIEW release remains unapproved and outside BE.8 mutation scope.

## Decisions before execution

Routine test selection and synthetic fixture design need no policy approval. Ask before any change to booking/financial behavior, API contracts, database schema, authentication architecture, provider operation, hosted access or REVIEW release. A complete 205-route live HTTP matrix may require more time than a focused smoke pass; record partial coverage honestly rather than redefining acceptance. No new decision is required merely to prepare this plan.

## Acceptance criteria

Flyway fresh and upgrade paths pass; selected regression suites and actual local HTTP role journeys pass; BE.6/BE.7 tests and provider crash-gap cases have execution records; cross-tenant negatives and current-role revocation are verified; provider calls remain mocked/captured; unique and repeated counts are exact; failures and untested routes remain explicit. BE.8 local completion requires evidence for its planned matrix, not source inspection. Production readiness additionally requires the separate hosted and operational gates.
