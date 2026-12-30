# BE.8 Development AppSail V59 deployment — 30 December 2026

## Outcome: deployed and basic hosted smoke passed; broader acceptance remains open

The existing **Development** AppSail `gullygroom-backend` was updated in place. No second AppSail service, plan purchase, image rebuild, Cloudflare routing change, Slate deployment, hosted migration, real provider transaction, or Production action occurred. The old `neondb` V50 database and encrypted backup remain preserved. The operator accepted temporary downtime and the absence of a verified V50 image rollback artifact.

## Identity and controlled execution

| Gate | Actual evidence |
| --- | --- |
| Archive | Existing `.release-be8/gullygroom-backend-be8-v59.tar`, 194,969,088 bytes, SHA-256 `5FDAD0CCF30739256B8584034323E3F416CC32DD3AED910B5A3BDBDF9577F6C0`; verified again immediately before upload. No local Docker rebuild. |
| Old service/config | Project `75931000000070001`, service `gullygroom-backend` ID `75931000000070031`, old deployment `75931000000144016` dated 27 December. Existing Development config was saved and round-trip verified in current-user DPAPI file `%LOCALAPPDATA%\GullyGroom\backups\appsail-development-v50-configuration-2026-12-30.dpapi.txt`. This is a configuration snapshot, **not** a deployable old image. |
| Drain | Operator disabled the Development service. Catalyst API returned `status=false`. Operator confirmed Overview showed **zero live instances** and every old instance had an end time. Latest reported old instance `674f16ee-a5e2-4890-8d58-b3b8f13ff450` ran 30 December 17:25:21.845–17:30:53.214 IST, ending after the 17:26 console modification. No DB or image update occurred before that termination evidence. |
| Target DB | `jdbc:postgresql://ep-floral-mode-awc37nom.c-12.us-east-1.aws.neon.tech:5432/neondb_v59?sslmode=require`, in Neon project `lively-surf-17058201`, branch `phase05-staging` (`br-fancy-fire-aw8htf3l`). The disabled service's full configuration readback returned database `/neondb_v59`, `SPRING_PROFILES_ACTIVE=prod`, `SPRING_FLYWAY_ENABLED=false`, and port 9000. No migration was run during deployment. |
| Redis/auth | Separate TLS Upstash host `wondrous-kiwi-174128.upstash.io:6379`, default user, Free Tier; read-only PING succeeded and host differs from V50. Rotated password is in current-user protected vault, not repository/report. Separate V59 RSA-2048 JWT pair, OTP HMAC, MFA and invitation keys were generated in the protected vault. New refresh cookie name `gg_v59_refresh_token`, Secure=true, SameSite=none; exact existing customer/admin CORS origins preserved. |
| Provider containment | Readback confirmed `EMAIL_PROVIDER=none`, `BOOKING_EMAIL_ENABLED=false`, `SMS_ENABLED=false`, media ingestion/cleanup/delivery=false, document storage=false, test refunds=false, admin bootstrap=false, no Razorpay credentials. Omitted route/dispute/online-payment/promotional/Stratus flags have source defaults `false`; absent provider credentials make payment client calls fail closed. No real provider call was made. |
| New deployment | Standalone Catalyst CLI archive upload to **existing** `gullygroom-backend` on port 9000 succeeded. Catalyst API subsequently returned deployment ID **`75931000000136414`**, status `success`, 30 December 17:50 IST. Service remained disabled during upload and readback. Operator then enabled it; API returned active=true, same deployment ID and V59 configuration. URL remained `https://gullygroom-backend-50048924081.development.catalystappsail.in`. |
| Application revision | New instance application startup log contained `build_revision=8fe3b27125224346444462d017c78f1e152417a3` (instance `7c094417-6e13-450c-80c5-3bce21425677`). This matches the frozen archive's image revision. Catalyst's service API did not expose an OCI image digest. |
| Post-start DB state | Read-only Neon query: `neondb_v59|59|0|0|invitation_shop|0|2|1` (database, Flyway rows, failed rows, invalid indexes, inherited NOT VALID constraint, disabled triggers, enabled promotional triggers, compatible function). Preserved `neondb|50|0|0|invitation_shop|0|0|0`. Thus no V50 migration and no additional V59 Flyway row were observed. |

## Hosted HTTP results

Evidence: `qa/evidence/appsail-v59-hosted-smoke-2026-12-30.json`, `qa/evidence/appsail-v59-direct-auth-denial-2026-12-30.json`, `qa/evidence/appsail-v59-customer-auth-denial-2026-12-30.json`, `qa/evidence/appsail-v59-admin-auth-denial-2026-12-30.json`.

- Direct `/actuator/health/readiness`: **200 JSON, UP**. Production readiness group includes DB and Redis.
- Direct AppSail URL and both existing custom domains: `/api/v1/status` **200 JSON, UP, v1**; `/api/v1/shops` **200 JSON**; protected `/api/v1/users/me` and `/api/v1/admin/mfa/status` **401 problem+json** without a session. Direct-origin CORS allowed the customer origin.
- Direct, customer and admin origins: `GET /api/v1/auth/csrf` **200 JSON** with `XSRF-TOKEN` cookie; one login for a nonexistent `example.invalid` identity on each origin returned **401 JSON** and issued no V59 refresh cookie. These are denial checks, not successful authenticated-role tests.
- An initial custom-domain CSRF probe using Python's default User-Agent received Cloudflare **1010 browser_signature_banned**. The same endpoint passed with the bounded smoke client's User-Agent; no Cloudflare setting was changed. This probe failure is recorded as tool-signature rejection, not an application authorization result.

## Configuration API issue and recovery during cutover

Catalyst rejected the first full environment update with HTTP 400 `environment_variables value has exceeded its maximum length`; no setting changed. A one-key test showed the API **replaces** the environment map, temporarily leaving only `SPRING_FLYWAY_ENABLED=false` while the service was disabled. The protected original 48-key V50 configuration was immediately restored and checked in memory. The undeployed V59 JWT pair was changed to a separate RSA-2048 pair, and unused old provider credentials/values were removed. The complete 37-key V59 configuration then succeeded and passed exact readback. The service was never enabled with the incomplete configuration.

## Remaining acceptance and recovery limits

- The V59 database has no provisioned synthetic four-role/MFA accounts. Authenticated Customer, Owner, Staff, Admin, MFA, logout/refresh, booking, payment/refund/settlement, and notification-worker hosted journeys were **not executed**. Separate approved account and mocked-provider acceptance is still needed; do not infer these from unauthenticated 401s.
- Catalyst did not expose a deployed OCI digest. The verified uploaded archive checksum, new deployment ID, and matching startup build revision establish the current candidate, with the digest limitation recorded.
- No immediately verified V50 image rollback artifact exists. The encrypted V50 backup and configuration snapshot do not restore the old image. If V59 fails, keep it contained and prepare a forward correction. Reconcile any V59 writes/provider effects before considering a return to V50.
- The historical **in-place V50-to-V59 migration** remains unverified; this release used a fresh V59 database. Production acceptance and the master outstanding register remain open.
