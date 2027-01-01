# Owner-only settlement digest Development release — 31 December 2026

## Confirmed defect and fix

Before this release, the Owner-only `GET /api/v1/notifications/settlement-digests` returned HTTP 200 to synthetic Customer and Staff accounts. The query scoped rows to the current recipient and active shop owner, so the responses did not establish a data leak, but they violated the Owner-only route contract. `BookingInbox.settlementDigests` now calls `SalonAccess.ownerActor()`, which checks the caller's current database role and active status before the digest query. The query's row-level owner/recipient checks remain in place.

Focused regression: `BookingInboxOwnerRoleTest` **2 run, 0 failures, 0 errors, 0 skips**. The backend was packaged with cached Maven dependencies and a 256 MiB heap. No unrelated full regression suite was repeated.

## Exact release artifact

| Item | Identity |
| --- | --- |
| Source commit | `cf9e304859f0342fd0b59174cc9a92968b1ba9ad` (only the two application files and focused test committed) |
| JAR SHA-256 | `6D1DAE51CBCA26153AFFB39C3399B4DD5410C7DE99A45CEF0713FA5A1C7C1ABD` |
| Docker image | `gullygroom-backend:be8-v60-owner-auth`, Linux amd64, non-root `gullygroom`, image ID `sha256:6f26eba15fa55ef9ae6b22a1229d28fba8e547a028115600e02249a98ee962f1` |
| Docker archive | `gullygroom_backend/gullygroom-backend-be8-v60-owner-auth.tar`, 194,999,296 bytes, SHA-256 `EFB713F8CCB59380DCB2FE6C95275B4BC63ABC4E9C3EAE99FDE5D41CDF468DCF` |
| Cached offline Trivy OS scan | Ubuntu 24.04, 148 packages, 0 critical, 0 high, 45 medium, 13 low. Exact report `.release-be8/scan/be8-v60-owner-auth-os-trivy.json`, SHA-256 `3603E2E81C5243D887577FA41FC4F71DF1CD6D0580B8C3495D21A2C0C3135133`. |
| Cached offline Trivy Java scan | 137 packages, zero reported findings. Exact report `.release-be8/scan/be8-v60-owner-auth-java-trivy.json`, SHA-256 `76C2830700DF1E86880902418F9330E5264D67C8BA604ECEA3D4A7E61AA9BBC8`. |

Scans used the saved archive in sequential network-disabled 384 MiB containers without Docker socket access. The cached database makes these point-in-time results; medium/low applicability and later advisory refresh remain GG-OUT-006 work.

## Development deployment and verification

The existing Catalyst Development AppSail service `75931000000070031` was updated once, from deployment `75931000000150012` to `75931000000154041`. No additional service, database, Cloudflare route or frontend was changed. The upload/upsert command returned before Catalyst's deployment metadata settled, so its immediate new-ID guard stopped; subsequent read-only status confirmed the new successful deployment. A private value-by-value comparison against the DPAPI-protected predeployment snapshot confirmed **all 37 environment variable names and values unchanged**, including `neondb_v59`, `SPRING_PROFILES_ACTIVE=prod`, `SPRING_FLYWAY_ENABLED=false`, Redis TLS, port 9000, 2 GiB memory, and absence of `BOOKING_TEST_REFUNDS`. The protected snapshot is `%LOCALAPPDATA%\GullyGroom\backups\appsail-development-pre-owner-auth-20261231T170357Z.dpapi.txt`.

Direct readiness returned HTTP 200 JSON; direct `/api/v1/status` returned HTTP 200 JSON with status UP. On the existing Customer custom domain, the three focused authenticated checks returned:

| Actor | Expected | Actual |
| --- | --- | --- |
| Owner A | 200 | 200 |
| Customer B | 403 | 403 |
| Staff | 403 | 403 |

The startup `build_revision` log line for the new hosted instance is requested from the operator; the deploy API and configuration readback identify deployment `75931000000154041`, and the changed endpoint behavior matches the candidate. GG-OUT-002 and 062 remain PARTIAL because the larger 219-route authorization matrix is unfinished. No financial or provider transaction was executed.

## Rollback preservation

The prior image `gullygroom-backend:be8-v60-refund-diag` remains locally available, ID `sha256:949424bf98c6b0ea5279d70458da4be57550712ddfdecb87248d666560f2408f`. Its archive `gullygroom_backend/gullygroom-backend-be8-v60-refund-diag.tar` remains 194,999,296 bytes with SHA-256 `50D2A6DA0B44E2239B2243FCC40FF5C292B6BAFFF7DB8268DB00E023068A3A67`. Existing protected backups and V50 database remain untouched. Returning to the old archive would also restore the Owner-only 200 defect, so rollback is an emergency service-recovery step, followed by a forward authorization correction.
