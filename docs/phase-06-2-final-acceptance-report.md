# GullyGroom Phase 06.2 Final Acceptance

Date: 2026-12-23. Branch `fix/phase-06-2-stratus`. Baseline commit: `b32ef74d390d966184c3f7cb644d5a998135214b`. Working tree was clean at preflight. Current uncommitted edits are the migration-count test correction, audit rollback test, Stratus PUT-401 test, this report, and LF normalization of `media-browser.mjs`.

## Executive decision

**NO-GO.** Local automated regression and runtime checks pass, but Cloudinary delivery, PostgreSQL 18 backup restoration, malware scanning/PDF security acceptance, and hosted AppSail 503 attribution remain unresolved.

## Acceptance results

| Gate | Status | Evidence |
|---|---|---|
| Backend final regression | PASS | `-Dtest=*Test`: 191 discovered, 189 passed, 0 failed, 0 errors, 2 skipped. Live acceptance classes excluded. `OperationsTest` 115/115; `StratusDocumentStorageTest` 8/8; `PostgresIntegrationTest` 9/9. |
| Skipped tests | NOT APPLICABLE | `BookingBrowserTest` and `OnboardingBrowserTest` are explicitly gated by `GG_BROWSER=true`; browser runs were not requested/configured. |
| PostgreSQL 17.12 migrations | PASS | Fresh and V27 upgrade integration, V1–V31; 9/9. Corrected the expected V27-to-latest migration count from 1 to 4. |
| PostgreSQL 18.7 compatibility | PASS | Isolated `PostgresIntegrationTest`, 9/9. This is migration/integration evidence, not backup restoration. |
| PostgreSQL backup restoration | BLOCKED | No approved backup artifact and isolated restore target were available. No production DB access. |
| Frontend tests | PASS | Vitest 147/147 after final formatting correction. |
| Frontend lint | PASS | `npm.cmd run lint`; only `media-browser.mjs` line endings were normalized. |
| Frontend production build | PASS | `npm.cmd run build`. |
| Cloudinary live delivery | BLOCKED | Existing acceptance stopped at probe 1 with HTTP 404, JSON, `Resource not found`. The failure is not evidence of a signature defect. An authorized asset lookup could not be completed because approved Cloudinary credentials were absent from the process environment. No upload/update/delete performed. |
| Stratus staging | PASS (historical live acceptance) | Opt-in Development staging class passed 1/1 with synthetic data. No implementation code changed after that acceptance; subsequent changes were tests/report/formatting. |
| Private document security | BLOCKED | Local auth, encryption, scanner fail-closed and lifecycle tests pass. No approved malware scanner or comprehensive PDF security validation; production document ingestion must remain disabled. Structural PDF checks are not malware scanning. |
| Redis recovery | PASS (automated local scope) | `RedisIntegrationTest` passed in final backend run. |
| Hosted AppSail 503 | BLOCKED | No timestamped AppSail/platform/Nginx logs or deployed image identity available. Root cause not attributed. |
| Hosted performance | NOT RUN | No new hosted benchmark or traces. Existing local measurements do not establish hosted performance causes. |
| Docker build | PASS | Local image `gullygroom-backend:phase-06-2-b32ef74`, linux/amd64; ID `sha256:9040b1038c0338af60c385e781fa7f6b5d823c35c955cde7e5984adddb38749d`. Revision label matches baseline; JAR SHA-256 `01c5ebcb876931ffb7b47e7ca1b05f70f48517f509382828cc292839f4d964e5`. |
| Docker runtime | PASS (local isolated scope) | Candidate ran against isolated PostgreSQL 17.12 and password-protected Redis. Nginx-mapped liveness/readiness and `/api/v1/status` each returned 200. Sample memory 337.2 MiB; CPU 1.16%. Graceful stop completed. Ephemeral JWT material and local-only credentials were not baked into the image. |
| Dependency vulnerability audit | NOT RUN | No approved vulnerability scanner execution in this pass. |

## Defect resolution

- Corrected the V27-to-V31 migration-count assertion; focused PostgreSQL 17 and 18 classes both passed.
- Added a deterministic `SUBMITTED` audit persistence failure test verifying the new document row rolls back before provider PUT.
- Added Stratus PUT-401 retry coverage verifying refreshed authorization and required PUT headers on both attempts.
- Normalized CRLF in `media-browser.mjs`; lint now passes.
- Docker startup probes used corrected synthetic local configuration. No application defect was attributed to earlier malformed local harness attempts.

## Outstanding owner actions

1. Provide a valid approved existing authenticated Cloudinary asset reference (public ID, version, resource and delivery type) and make Cloudinary credentials available via protected process configuration. Do not paste secrets in chat. Then run the five read-only probes once.
2. Provide the AppSail 503 time window, safe app/container and Nginx access/error log excerpts, platform restart/OOM/instance events, deployed image digest/source revision, and available CPU/memory metrics.
3. Identify an approved isolated PostgreSQL 18 restore target and backup artifact. Restore only to that target and verify schema/history, representative integrity, constraints/indexes and application connectivity.
4. Approve a vetted per-document malware scanner and PDF validation approach before enabling private document ingestion for real users.

## Commands executed

- `Set-Location gullygroom_backend; .\mvnw.cmd -ntp '-Dtest=*Test' test` — 189 passed, 0 failed, 0 errors, 2 skipped.
- `Set-Location gullygroom_backend; .\mvnw.cmd -ntp '-Dtest=PostgresIntegrationTest' test` — 9/9.
- `Set-Location gullygroom_backend; .\mvnw.cmd -ntp '-Drc.pg18=true' '-Dtest=PostgresIntegrationTest' test` — 9/9.
- `Set-Location gullygroom_frontend; npm.cmd run lint` — PASS; `npm.cmd test` — 147/147; `npm.cmd run build` — PASS.
- Local Docker build/inspect and isolated container runtime probes; no image publication or deployment.

No production database or infrastructure was modified. No commit, push, merge, deploy or Phase 07 work was performed.
