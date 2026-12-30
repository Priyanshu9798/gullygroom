# BE.8 AppSail cutover local continuation — 30 December 2026

## Decision: BLOCKED for hosted deployment

The frozen V59 image and archive remain unchanged. The archive SHA-256 is `5FDAD0CCF30739256B8584034323E3F416CC32DD3AED910B5A3BDBDF9577F6C0`; image ID is `sha256:39e007979bdff5d48d8ff74887aa27980690292f0335945e79aa4eeb4a135c6b`. Prior focused acceptance remains 245/245 passed. No hosted deployment, configuration edit, service disable/enable, database migration, provider transaction, Cloudflare change, or Production access occurred.

The operator supplied Development service `gullygroom-backend`, project `75931000000070001`, latest previously observed deployment `75931000000144016`, and previous successful deployment `75931000000137008`. These are **operator-supplied deployment IDs**, not a verified current image digest or a restorable archive. The Catalyst CLI available locally confirms the project but has no read-only AppSail configuration/deployment command. The requested redacted current console evidence has not yet been received. Do not infer current `DB_URL`, Redis target, health probe, settings, or rollback binary from the IDs.

## Rollback artifact search

Local Docker currently contains only `gullygroom-backend:be8-v59` among GullyGroom backend images. Authorized local archive search found:

| Archive | SHA-256 | Inspection | V50 rollback verdict |
| --- | --- | --- | --- |
| `Downloads/gullygroom-backend.tar` | `9954E186A46D48681BA93103C2AAD789B359527B373C71F723DE0316708A6B9D` | Older `gullygroom-backend:local`, created 13 Dec; no build revision/JAR label | Not proven V50-compatible or deployed |
| `gg-v10-release/zoho-v10.tar` | `A1E00D23D7631128DD20D7593D9153B3898443EAA1EEB2203AC76457135F8124` | `priyanshu787/gullygroom-backend:zoho-v10`, JAR `247d2f42429f24c9c034dbbc18415a6116b13a7a3be782ff92ea1b4e9658477e`; accompanying release documents V27 | Too old for V50 |
| `gg-v10-release/rollback-candidate-v9.tar` | `4CF3A9FA22910CFCFF93225AB2BCE5028015F4638A4F35E4D1B4EA14032242E9` | `zoho-v9`; accompanying preflight documents V1–V18 only | Too old for V50 |

No **exact V50-compatible deployed artifact** was recovered. A recreated V50 artifact could be built from a verified historical source commit only after matching the deployed JAR/source and testing against a disposable V50 fixture; it would not be the exact deployed artifact. No reconstruction or image rebuild was performed. A deployable rollback archive or a verified platform redeploy of the exact prior deployment remains a hard gate.

## Focused frozen-image database safety test

`scripts/verify-be8-flyway-disabled-local.cjs` used disposable PostgreSQL 18, Redis, generated secrets, no provider keys, and the frozen image ID. Containers and network were removed. Test results:

| Case | Actual result |
| --- | --- |
| First start on empty V59 fixture | Ready; Flyway V1–V59, `59|59|0` |
| Restart same image on migrated V59 with `SPRING_FLYWAY_ENABLED=false` | Ready; Flyway history digest unchanged |
| Start same image on a separate V50 fixture with `SPRING_FLYWAY_ENABLED=false` | Not ready; JPA schema validation failed; Flyway remained `50|50|0` |

The first attempt stopped after the V59 check because the Windows helper launched Maven incorrectly. The corrected helper then passed both cases. No application source or image changed. The test proves the frozen image honors the Flyway-disable flag and that this V50 fixture fails closed under JPA validation. It does **not** prove every possible wrong database fails or that the old image cannot start on V59. The production validator checks a PostgreSQL URL and credentials but does not require the database name `neondb_v59`. Therefore use `SPRING_FLYWAY_ENABLED=false` for the proposed V59 deployment, and require a database-scoped credential or another independently verified fail-closed target guard. A minimal explicit startup guard would require a justified source change, image rebuild, focused retest and separate approval; the frozen image cannot be claimed to contain it.

## Cutover configuration and sequence

The proposed Development `DB_URL` is `jdbc:postgresql://ep-floral-mode-awc37nom.c-12.us-east-1.aws.neon.tech:5432/neondb_v59?sslmode=require`; owner is `neondb_owner`. The rotated Development database credential exists in the protected local vault. The current service's actual `DB_URL` and its secret transfer mechanism remain unverified. Required release controls: `SPRING_FLYWAY_ENABLED=false`, `SPRING_PROFILES_ACTIVE=prod`, exact CORS origins, secure cookies/CSRF, a separate Redis instance or proven logical namespace, Development-only JWT key separation to prevent old JWT subject/user-ID collisions, MFA and invitation encryption keys, and all real provider/financial, email, SMS and media dispatch disabled until separately approved. The local vault has no Redis password or MFA key entry; this does not establish what exists in AppSail. Do not reuse old JWT signing keys for newly seeded numeric user IDs without proving non-collision. New DB has no old refresh-session rows; existing refresh cookies must fail.

The conditional maintenance sequence is: capture old deployable artifact and exact redacted configuration; fence direct/proxied writes and webhook acknowledgments; disable Development AppSail; verify **all** old instances and schedulers stopped; set V59 DB/Redis/session/provider controls while disabled; import only the verified V59 archive; verify no old image started on V59 and no new image started on V50; enable; validate revision, DB+Redis readiness, JSON status and both existing custom-domain API routes, then conduct separately approved synthetic authenticated acceptance. Catalyst documentation supports editing configuration and deploying while a service is disabled, but does not document an atomic image-plus-env transaction or guarantee that disabling drains running workers. The sequence remains conditional on a platform-specific drain/instance proof. The existing Cloudflare Worker and domains remain unchanged.

The exact backend-only command, after these gates and final approval, is in `BE8_APPSAIL_V59_CUTOVER_PREFLIGHT_2026-12-30.md`. It runs `catalyst.cmd --project 75931000000070001 deploy appsail --name gullygroom-backend --source "docker-archive://<verified absolute V59 tar path>" --port 9000` from the original Catalyst project directory; it does not set environment variables. Never use broad `catalyst deploy` for this cutover.

## Rollback and approval boundary

Rollback requires disabling/draining the V59 service, reconciling all writes/provider effects since cutover, restoring the **exact V50-compatible** backend artifact together with its preserved V50 `DB_URL` and old Redis/session configuration while disabled, verifying the image/DB pairing, then enabling and checking readiness/security. `neondb` V50 and its encrypted backup remain preserved. Old Slate releases are restored only if separately changed. No data overwrite, Redis flush, or blind financial replay is allowed.

**Still required before a final deployment approval request:** redacted Development AppSail Overview/Deployments/Configuration showing current image artifact/revision, current DB host/name, env-variable names, port 9000, memory/disk, startup command, health probe and instance history; a deployable exact V50-compatible rollback artifact or verified redeploy mechanism; a proven disabled/drain/no-mixed-version method; Redis isolation and JWT/provider setting evidence. Historical V50-to-V59 in-place upgrade acceptance, hosted four-role/MFA/financial testing, and proxy rollback revision remain open. No outstanding register item is closed by these local tests.
