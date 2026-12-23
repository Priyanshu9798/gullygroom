# GullyGroom Phase 06.2 Final Acceptance

Date: 2026-12-24. Branch `fix/phase-06-2-stratus`. Development candidate commit: `9701c17915b92450dab98947db66f914395fc77b`. The successful regression evidence below is reused; no tests were rerun for this deployment. The Cloudinary acceptance fixture reference/version in that commit was not re-probed by the release smoke checks.

## Executive decision

**NO-GO.** Local automated regression and runtime checks pass, but Cloudinary delivery, PostgreSQL 18 backup restoration, malware scanning/PDF security acceptance, and hosted AppSail 503 attribution remain unresolved.

## Acceptance results

| Gate | Status | Evidence |
|---|---|---|
| Backend final regression | PASS | `-Dtest=*Test`: 191 discovered, 189 passed, 0 failed, 0 errors, 2 skipped. Live acceptance classes excluded. `OperationsTest` 115/115; `StratusDocumentStorageTest` 8/8; `PostgresIntegrationTest` 9/9. |
| Skipped tests | NOT APPLICABLE | `BookingBrowserTest` and `OnboardingBrowserTest` are explicitly gated by `GG_BROWSER=true`; browser runs were not requested/configured. |
| PostgreSQL 17.12 migrations | PASS | Fresh and V27 upgrade integration, V1–V31; 9/9. Corrected the expected V27-to-latest migration count from 1 to 4. |
| PostgreSQL 18.7 compatibility | PASS | Isolated `PostgresIntegrationTest`, 9/9. This is migration/integration evidence, not backup restoration. |
| PostgreSQL backup restoration | DEFERRED FOR PRODUCTION | The owner approved `phase05-staging` as disposable development data. Independent PostgreSQL 18.7 backup restoration remains incomplete: the one protected credential authentication attempt failed. This is not production approval. |
| Frontend tests | PASS | Vitest 147/147 after final formatting correction. |
| Frontend lint | PASS | `npm.cmd run lint`; only `media-browser.mjs` line endings were normalized. |
| Frontend production build | PASS | `npm.cmd run build`. |
| Public Cloudinary media delivery | PASS (smoke scope) | A public salon listing returned an image URL on `res.cloudinary.com`; one read-only image GET returned HTTP 200, `image/jpeg`, 5,224 bytes. The separate five-probe authenticated Cloudinary acceptance remains blocked: its changed fixture was not re-probed. No upload/update/delete performed. |
| Stratus staging | PASS (historical live acceptance) | Opt-in Development staging class passed 1/1 with synthetic data. No implementation code changed after that acceptance; subsequent changes were tests/report/formatting. |
| Private document security | BLOCKED FOR REAL DOCUMENTS | Current Development image keeps `DOCUMENT_STORAGE_ENABLED` false by default. This working tree now contains PDFBox structural checks and a private HTTPS scanner adapter; 10 focused parser/scanner unit tests and `OperationsTest.privateDocumentLifecycle` (1/1) passed locally. These changes are not deployed, and no actual scanner service/signature feed or adversarial PDF corpus has been accepted. Production document ingestion remains disabled. |
| Redis recovery | PASS (automated local scope) | `RedisIntegrationTest` passed in final backend run. |
| Hosted AppSail 503 | UNATTRIBUTED | Earlier direct probes showed readiness/liveness/shops 503 followed by 200 roughly 40 seconds later. On this deployment, readiness also returned transient 503 before reaching 200; liveness and shops then returned 200. The checked-in hosted record notes the proxy maps upstream 502/504 to 503; timings were below the configured read timeout. No instance, supervisor, restart, JVM/Flyway, or upstream-connect logs were available, so these observations do not identify startup as the root cause. |
| Hosted performance | NOT RUN | No new hosted benchmark or traces. Existing local measurements do not establish hosted performance causes. |
| Docker build | PASS | Local image `gullygroom-backend:phase-06-2-b32ef74`, linux/amd64; ID `sha256:9040b1038c0338af60c385e781fa7f6b5d823c35c955cde7e5984adddb38749d`. Revision label matches baseline; JAR SHA-256 `01c5ebcb876931ffb7b47e7ca1b05f70f48517f509382828cc292839f4d964e5`. |
| Docker runtime | PASS (local isolated scope) | Candidate ran against isolated PostgreSQL 17.12 and password-protected Redis. Nginx-mapped liveness/readiness and `/api/v1/status` each returned 200. Sample memory 337.2 MiB; CPU 1.16%. Graceful stop completed. Ephemeral JWT material and local-only credentials were not baked into the image. |
| Dependency vulnerability audit | NOT RUN | No approved vulnerability scanner execution in this pass. |
| Development deployment | PASS | Committed candidate `9701c17915b92450dab98947db66f914395fc77b` deployed to existing Catalyst Development project `75931000000070001`, AppSail `gullygroom-backend`, and Slate `gullygroom-frontend`. Backend URL: `https://gullygroom-backend-50048924081.development.catalystappsail.in`; Slate URL: `https://gullygroom-frontend-ambthhjm.onslate.in`. No Production deploy. |
| Development smoke checks | PARTIAL PASS | Backend readiness/liveness recovered to HTTP 200; `/api/v1/shops` and `/api/v1/status` returned 200. Slate `/login` and its built JS asset returned 200. `/api/v1/auth/csrf` returned 200. No synthetic login credential was available, so authenticated login was not attempted. Anonymous booking options returned the expected 401; no booking was created. One public Cloudinary image GET returned 200 as above. |
| Development Flyway V29–V31 | PASS (startup evidence) | Source was reported at V28. The deployed JAR contains V29–V31 and has Flyway enabled with `validate-on-migrate: true`. The new service reached readiness and served DB-backed `/api/v1/shops` after deployment; a Flyway startup failure would prevent application readiness. This is operational startup evidence; no direct SQL history query was made because the protected staging DB credential authentication failed. |
| Published image artifact | PASS (AppSail archive) | Unique tag `gullygroom-backend:phase062-dev-9701c17915b9`; linux/amd64 OCI index `sha256:9051a88bc2d37e1f566ae9f3648f877d04771a15ec658c0f24f10f14d4463186`; platform manifest `sha256:c63e181e99a022f94365b5626b02e51137c7bb788e3041727088a548390f3689`. AppSail archive SHA-256 `0c2d928efbf7bf258da006e8d1c89d2ff2ef601b5d34bc187c2024690cf32220`, stored in local Temp and uploaded by Catalyst. No public container-registry push. JAR SHA-256 `5e14a67ad1acc59b6e7433360ff892509cc69d86db7e9245ff2d0963cc0eee4c`. |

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

No production database or infrastructure was accessed or modified. No Phase 07 work was performed.

## Development release preparation

**Production decision remains NO-GO.** Development-only deployment against owner-approved disposable `phase05-staging` succeeded. PostgreSQL backup restoration is deferred for production. Document malware/PDF security acceptance remains unresolved; private-document ingestion remains disabled by default (`DOCUMENT_STORAGE_ENABLED=false`) and this release supplied no document credentials or enablement. Effective remote environment values were not independently inspected. AppSail 503 behavior remains unattributed.

Commit `9701c17915b92450dab98947db66f914395fc77b` contains the reviewed acceptance report and Cloudinary read-only acceptance fixture reference/version. The fixture reference has not been re-probed; the previous passing regression evidence does not include this live acceptance change.

~~~powershell
git status --short --branch
git diff --check
git diff -- docs/phase-06-2-final-acceptance-report.md gullygroom_backend/src/test/java/com/gullygroom/operations/CloudinaryDeliveryLiveAcceptance.java
~~~

Approved Development targets were Catalyst project `gullygroom` (`75931000000070001`), AppSail `gullygroom-backend`, Slate `gullygroom-frontend`. Backend AppSail and Slate deployment both succeeded. No production deployment was made or authorized by this Development approval.
