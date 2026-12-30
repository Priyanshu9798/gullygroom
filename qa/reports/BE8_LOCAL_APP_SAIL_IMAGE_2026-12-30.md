# BE.8 local AppSail image verification — 30 December 2026

**Later focused continuation:** Java dependency scanning completed with 137 detected packages and zero reported Java findings; authenticated and mocked-provider focused tests passed 245/245 in their final runs. The image and archive were not rebuilt. See `BE8_APP_SAIL_FINAL_LOCAL_ACCEPTANCE_2026-12-30.md` for exact evidence levels and failed fixture attempts. The earlier scan and workflow limitations below describe the state at the time of this initial report.

## Outcome

The deployable Linux amd64 candidate `gullygroom-backend:be8-v59` was built, exercised against disposable PostgreSQL 18 and Redis, and exported locally. This is **local image acceptance only**. No hosted database, provider, AppSail, Slate, Cloudflare or Production resource was accessed or changed. The encrypted Development backup rehearsal remains unexecuted and separate.

| Identity | Verified value |
| --- | --- |
| Application source revision | `8fe3b27125224346444462d017c78f1e152417a3`; backend tree unchanged through local verification commit `809cf15` |
| Reused JAR | `gullygroom_backend/target/gullygroom-backend-0.1.0-SNAPSHOT.jar` |
| JAR SHA-256 | `1BAFA2DD0646E213CC2D2EBC5ED954691976E480FEC33FF52A477EF630BAFCD3` |
| Image tag | `gullygroom-backend:be8-v59` |
| Image ID | `sha256:39e007979bdff5d48d8ff74887aa27980690292f0335945e79aa4eeb4a135c6b` |
| Image size | 643,515,842 bytes |
| Export | `.release-be8/gullygroom-backend-be8-v59.tar`, 194,969,088 bytes |
| Export SHA-256 | `5FDAD0CCF30739256B8584034323E3F416CC32DD3AED910B5A3BDBDF9577F6C0` |

Build command executed from `gullygroom_backend`:

```text
docker buildx build --platform linux/amd64 -f Dockerfile.zoho.clean --build-arg APP_SHA256=1BAFA2DD0646E213CC2D2EBC5ED954691976E480FEC33FF52A477EF630BAFCD3 --build-arg GG_BUILD_REVISION=8fe3b27125224346444462d017c78f1e152417a3 -t gullygroom-backend:be8-v59 --load .
```

The archive was produced with the complete command `docker save -o gullygroom-backend-be8-v59.tar gullygroom-backend:be8-v59` in `.release-be8`. That directory is ignored by Git. The Dockerfile copied only the hashed JAR, startup assets and observer agent into the Java 21 runtime image. In-container checks found OpenJDK 21.0.13.1, user/group `gullygroom` (UID/GID 999), Nginx 1.24.0, declared port 9000, expected revision file and label, exact JAR hash, and valid startup shell syntax. `start-zoho.sh` binds Nginx to 9000 and starts Tomcat on loopback 8080; it supervises both processes and bounds shutdown. The image configuration contained seven environment entries and **no sensitive variable names** by a redacted name check. This check does not prove absence of all secret-looking bytes inside the JAR.

## Disposable local acceptance

`scripts/verify-be8-image-local.cjs` created a fresh Docker network, PostgreSQL `18-alpine`, password-protected Redis, and a 1 GiB limited production-profile backend with generated fixture-only RSA, MFA, invitation, OTP and database secrets. Media, email, SMS and external provider delivery were disabled. All fixtures and the network were removed after each run. The final run passed:

- Fresh Flyway V1–V59: `59|59|0` successful/current/failed.
- Readiness: 15.85 seconds; `/api/v1/status`, `/shops`, `/amenities` and `/auth/csrf` returned 200 JSON.
- Anonymous admin monitoring, owner shops, visits and notifications returned 401; anonymous logout returned 403. These are denial checks, not authenticated role or logout acceptance.
- One resource sample: 345.9 MiB of the 1 GiB app limit and 0.58% CPU. This is not a peak or load benchmark.
- Container shutdown: 2.35 seconds, exit 143, `OOMKilled=false`, supervisor completion logged, no grace-expiry log.

Two initial fixture attempts failed before readiness because the production profile required MFA and invitation encryption keys. The helper now generates disposable keys; the third run passed. The failures were fixture configuration errors, not a changed application or image. Focused local backend and frontend regression evidence from the earlier BE.8 checkpoints was retained because the application source was unchanged. No full 734-test regression was repeated.

Authenticated Customer, Owner, Staff and Admin sessions, fresh MFA, actual logout/session revocation, booking and financial mutation safety, and notification-worker recovery were **not executed against this image**. Existing prior focused HTTP/integration evidence remains relevant but is not equivalent to a passing image-specific four-role workflow. Image acceptance for those scenarios remains open. The disposable image check made no financial request and no provider transaction.

## Security scan and compatibility limit

A first proposed scanner command was rejected by automatic approval review because mounting the Docker socket into a downloaded Trivy container would grant it broad control of the local daemon. A later scan used the exported archive as a read-only mount, with no Docker socket. The complete Java scan did not finish: its approximately 976 MiB Java vulnerability database transfer remained stalled after reporting 100%, and the scan was stopped. The bounded OS-only archive scan completed and reported **0 critical, 0 high, 45 medium, 13 low** Ubuntu 24.04 package findings in `.release-be8/scan/be8-v59-os-trivy.json`. Java dependency vulnerability status remains **unverified**; do not describe the image as vulnerability-cleared.

The image is a plausible AppSail OCI archive with port 9000 and production-profile startup, but hosted AppSail import, health probe, environment-variable completeness, deployed release identity and rollback remain unverified. The saved image archive is ready for review; deployment requires separate approval after the encrypted Development backup/restore gate and coordinated V59 database cutover design.
