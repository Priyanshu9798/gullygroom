
# Phase 07 Remaining Work — Progress Checklist

- [x] **1. Recover current project state**: Inspected Git (`feature/phase-07-payments-settlements` at `6f081d7`), `docs/phase-07-final-acceptance-report.md`, `docs/phase-07-frontend-design-and-acceptance.md`, and verified `%LOCALAPPDATA%\GullyGroom\phase07-secrets.clixml` exists.
- [ ] **2. Complete remaining administrator security (Backend)**:
  - [ ] Inspect existing auth, session, and RBAC implementation.
  - [ ] Mandatory administrator TOTP MFA (Google Authenticator / standard TOTP).
  - [ ] Encrypted TOTP secrets using securely managed encryption key.
  - [ ] Hashed, single-use recovery codes + controlled account recovery.
  - [ ] Short-lived admin sessions, secure cookie config, CSRF protection where applicable.
  - [ ] Login & MFA rate limiting, TOTP replay protection.
  - [ ] Session revocation & logout.
  - [ ] Fresh MFA verification for sensitive financial/security operations.
  - [ ] Admin auth & financial audit logs.
  - [ ] Secure first-admin provisioning (no default passwords / public registration) & allowlisting.
  - [ ] Document application-level MFA vs Cloudflare Zero Trust network isolation.
- [ ] **3. Finish administrator frontend integration (`gullygroom_admin`)**:
  - [ ] Admin login, MFA enrollment (QR code), MFA verification.
  - [ ] Recovery code handling, session expiry & logout.
  - [ ] Sensitive-operation reauthentication.
  - [ ] Unauthorized & forbidden states, secure admin onboarding.
- [ ] **4. Local security & regression acceptance**:
  - [ ] Targeted backend security/MFA/RBAC tests.
  - [ ] Admin & customer frontend tests, lint, typecheck, production builds.
  - [ ] Browser verification on desktop and mobile.
- [ ] **5. Database release readiness (Neon Development)**:
  - [ ] Verify current Development DB state & recovery point (`backup-before-phase07-20261225`).
  - [ ] Apply pending validated migrations (V32+) and verify integrity.
- [ ] **6. Development deployment**:
  - [ ] Backend (Catalyst AppSail), Customer frontend (Catalyst Slate), Admin frontend.
  - [ ] HTTPS, CORS, health/readiness, deployed commit/build verification.
- [ ] **7. Hosted Razorpay Test Mode acceptance**:
  - [ ] Synthetic booking, split/full payments, signatures, webhooks, refunds, journals, settlements, disputes, OTP, offers.
- [ ] **8. Finalize Phase 07**:
  - [ ] Update acceptance reports with all evidence, GO/NO-GO decisions, rollback procedure.
  - [ ] Commit and push to `feature/phase-07-payments-settlements`.

## Blockers & Script Hardening — 25 December 2026
- **Blocker**: Docker Desktop engine unavailable (`503` on `npipe://localhost:2375`); no native `psql`/`postgres` installed locally. `FlywayV50MigrationTest` cannot run locally until Docker Desktop is restored.
- **Completed**:
  - Updated `scripts/run-neon-dev-migrations.ps1` with `-Dflyway.ignoreMigrationPatterns=*:pending` for preflight `flyway:validate`, strict post-migration `flyway:validate`, and empty-credential/prod-URL guards.
  - Updated `scripts/run-razorpay-test-acceptance.ps1` with `rzp_test_*` verification, readiness check, and invalid webhook signature rejection check.
