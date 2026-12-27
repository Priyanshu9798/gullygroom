# Phase 07B — Administrator Security Settings and MFA Replacement

## Scope

Development/local implementation only. No hosted database, credentials, deployment, Razorpay transaction or production system was accessed.

## Implemented

- Added Flyway V51 `admin_mfa_replacement_challenges` persistence.
- Added `AdminMfaReplacementChallenge` entity and pessimistic-lock repository.
- Added `POST /api/v1/admin/mfa/replacement/start`.
- Added `POST /api/v1/admin/mfa/replacement/confirm`.
- Added `POST /api/v1/admin/mfa/replacement/cancel`.
- Start requires an active allowlisted ADMIN, current password and either current TOTP or a valid unused recovery code.
- Pending secrets are encrypted with the existing TOTP encryption service and remain separate from the active credential.
- Challenges are five-minute, session-bound, single-use and attempt-limited.
- Confirmation atomically replaces the encrypted secret, consumes recovery authorization when used, regenerates recovery codes, revokes prior sessions, creates a new MFA session and records an audit event.
- Cancellation leaves the active credential and recovery codes unchanged.
- Added admin-only `/admin/security` frontend route with profile display, replacement wizard, recovery-code display, cancellation and sensitive-state clearing.
- Added provider-independent post-confirmation security notification through the existing `EmailSender`; delivery failure is non-fatal after credential/session mutation.
- Added bounded, idempotent scheduled deletion of expired unconsumed replacement challenges; active credentials are never touched.

## Security decisions

The old authenticator remains active until successful confirmation. Passwords, TOTP values, secrets and recovery codes are not logged or persisted in browser storage. No email-only reset or MFA bypass was added. Existing sessions are revoked after successful replacement; JWT authorization remains session-bound through the existing status converter.

## Local verification

| Check | Result |
|---|---|
| Backend compile | PASS — Maven `-DskipTests compile` |
| Existing AdminMfaSecurityTest | PASS — 6/6 |
| Admin frontend affected tests | PASS — 37/37 in `http-workspace.test.jsx` and `stabilization.test.jsx` |
| Admin production build | PASS — Vite build |
| Migration validation | PASS indirectly in AuthIntegrationTest context — V1–V51 applied and validated |
| New frontend replacement-specific regression suite | PASS — `SecuritySettings.test.jsx`, 4/4 |
| Repaired administrator authentication regression | PASS — `AuthIntegrationTest#repairedAdministratorAuthenticatesThroughMfaAndReadsProfile` |
| Expired challenge cleanup implementation | IMPLEMENTED — targeted repository deletion, bounded by expiry and null consumed state |
| Dedicated backend replacement integration class | PASS — `AdminMfaReplacementIntegrationTest`, 4/4 with `-DforkCount=0` |
| Recovery/notification/active-challenge additions | PASS — 3 focused methods passed individually |
| JVM crash diagnosis | RESOLVED — native-memory allocation failure in the C2 compiler thread; no application exit or lifecycle defect |
| Hosted deployment/acceptance | NOT APPLICABLE — explicitly not performed |

## Final regression status

27 December restored-Docker continuation: `mvn -Dtest=AdminMfaReplacementIntegrationTest -DforkCount=0 test` passed the complete updated class, **17 run, 17 passed, 0 failed, 0 errors, 0 skipped** against disposable PostgreSQL 17 and Redis. The affected `mvn -Dtest=AdminMfaSecurityTest -DforkCount=0 test` passed **6/6**. Previously verified `SecuritySettings.test.jsx` remains **4/4 PASS**. Normal forked/CI execution remains unverified after the earlier native memory crash.

Focused evidence includes replacement rollback after a test-only PostgreSQL trigger fails recovery-code insertion; original secret, recovery-code use state, session count and challenge consumption remain unchanged. A bounded two-worker confirmation has exactly one success. The prior administrator token first accesses `/api/v1/admin/finance/reconciliation` with HTTP 200, then receives HTTP 401 after replacement; its refresh cookie also receives HTTP 401. Five invalid new-TOTP attempts persist their counts and failure audit events; the valid code is blocked afterward. Twenty repeated valid challenge starts consume the Redis limit; the next is rejected. Persisted audit fields are checked for password, TOTP secret, recovery code and token disclosure. The test provider confirms notification delivery; a simulated provider failure does not undo replacement. Expired cleanup preserves active credentials and valid challenges. Account-status, role, allowlist, cross-account, cross-session, replay and credential-version guards have regression assertions. Settlement reconciliation rejects stale MFA and accepts fresh MFA over HTTP.

No hosted MFA replacement was executed in this continuation. Loss of both authenticator and recovery codes still requires separate secure operator-assisted recovery; no email-only reset exists.
