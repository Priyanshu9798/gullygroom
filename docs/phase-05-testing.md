# Phase 05 verification

## Automated suites

Run from gg-booking using Java 21, Docker Desktop, Node and the existing locked dependencies. Testcontainers supplies disposable PostgreSQL 17 and Redis. Tests use synthetic identities and mocked payment calls. Keep provider variables and delivery switches unset.

~~~powershell
Set-Location gullygroom_backend
.\mvnw.cmd clean verify
Set-Location ../gullygroom_frontend
npm run lint
npm run build
npm test
Set-Location ..
git diff --check
git status
git diff --stat
~~~

OperationsTest uses the existing Spring fixture and real JDBC transactions. Two independent customer threads wait on a barrier, then request the same slot. Exactly one succeeds. Independent SQL attempts isolate staff, chair and customer conflicts. Other cases cover idempotent holds, manual approval, rejection, expired holds, multi-service terms, alternate proposals, ownership, active membership, lifecycle transitions, late captures, provider retries, duplicate delivery, invalid amount, cancellation, refund dispatch, group rollback, offline replay and demo seeding. VisitsTest covers deterministic request hashing, HMAC, exact captured amount and adjacent intervals. The existing calendar cases exercise breaks, leave and holidays. The expiry recovery test reconstructs the worker over persisted rows. A full process restart remains a separate rehearsal.

Vitest covers customer, owner, staff and delegated receptionist API selection and permission-dependent controls alongside the existing mock-mode and Phase 04 tests. No browser end-to-end or provider session was run. See [the completion report](phase-05-completion-report.md) for actual results.

## Optional local demo for later use

Use an isolated development PostgreSQL database named gullygroom_phase05 on localhost or 127.0.0.1. Configure DB_URL, DB_USERNAME, DB_PASSWORD, REDIS_HOST, REDIS_PORT and existing auth variables from the backend example. Select SPRING_PROFILES_ACTIVE=dev, SERVER_PORT=8081 and APP_DEMO_BOOKING=true. Choose a private BOOKING_DEMO_PASSWORD of at least 12 characters. Do not combine with other demo seeds. The runner refuses nonlocal JDBC URLs, excludes prod and uses a transaction advisory lock. It skips a previously initialized fixture and does not change existing passwords.

Fictional accounts use gg05- followed by lowercase role, one-based number and @example.invalid. There is one admin, two owners, four staff and five customers. The two salons gg05-demo-1 and gg05-demo-2 use automatic and manual approval respectively. Each has two chairs, Trim and Shave, two assigned staff, daily opening hours, shifts and breaks.

For the later sandbox exercise use VITE_DATA_MODE=http, VITE_API_BASE_URL=http://localhost:8081/api/v1, VITE_BASE_PATH=/ and frontend port 3000. Follow the [deferred payment steps](phase-05-razorpay-setup.md).
