# BE.8 hosted Development defect fixes — 30 December 2026

Scope: Development only. Source checkpoint `d438ebb863d1f0698776499ca13881aaa3173c35`. Existing V50 database, V59 migration history, Customer Slate, Cloudflare routing and Production were unchanged. No real provider call was made.

## Booking slot timeout / 503

Before the fix, authenticated `/api/v1/visits/slots` timed out through the Customer domain and returned 503 on a bounded repeat. It also returned 503 directly through AppSail with the authorized Customer Origin; status and login paths were healthy. This distinguishes the slot failure from the earlier pre-Tomcat cold-start 503 sample and from Cloudflare routing.

Read-only V59 diagnostics found PostgreSQL 18.7, one active split-payment policy, expected shop/staff/service assignment and seven saved schedule windows, applicable indexes, one active and three idle database sessions. Seven small metadata queries each took approximately 257–262 ms from this laptop to Neon. The slot implementation offered 34 times and called `introductoryWaivers` for each; that method repeated a shop lock and up to three additional database reads per time. The resulting repeated remote round trips explain the request crossing the approximately 30-second failure window. AppSail request/SQL logs were not independently exported, so the exact server-side breakdown is still missing. No index, DB credential, Redis, or pool setting was changed.

The fix loads introductory waiver eligibility once per slot search within its transaction, then applies it to each quote. Individual quote/hold paths still evaluate eligibility at their own transaction boundary. A new integration regression asserts one eligibility lookup across more than ten available times. Focused PostgreSQL 18 integration tests: **3 passed, 0 failed, 0 skipped**. The new Linux amd64 AppSail image passed disposable PostgreSQL 18/Redis smoke: Flyway 59/59, readiness, JSON public APIs, protected-route denial, clean shutdown; observed 338.6 MiB of 1 GiB at 0.69% CPU.

| Backend artifact | Identity |
|---|---|
| Source | `d438ebb863d1f0698776499ca13881aaa3173c35` |
| JAR SHA-256 | `C76E7A6BE6475F0164A2896E361503065C2FE15B8132100D307DA3888C977D51` |
| Image ID | `sha256:1eaf588056e5d46bd08775ddd2ec97b374e4103fc70eb434aba5ddc3e843a30a` |
| Archive | `.release-be8/gullygroom-backend-be8-v59-slotfix.tar`, 194,969,600 bytes, SHA-256 `A852542730E1572474FC9E8BAECD3C2E2EE7629C0156AF9D5EA3E1B5B02C6833` |
| Existing AppSail service | `75931000000070031`, new deployment `75931000000136421`; old deployment `75931000000136414` and original verified V59 archive retained as rollback references |

Live configuration readback after deploy: `DB_URL` targets only `/neondb_v59` at the confirmed Development endpoint; `SPRING_PROFILES_ACTIVE=prod`; `SPRING_FLYWAY_ENABLED=false`; isolated V59 Redis TLS host unchanged; `EMAIL_PROVIDER=none`, `BOOKING_EMAIL_ENABLED=false`, no Razorpay credentials. AppSail service remained active; readiness briefly returned 503 during image transition, then direct and both custom-domain API status returned 200 JSON. Customer-domain slot search returned **200 with 34 times**, then **200 with 31 times in 4,253 ms** after the one confirmed booking. A Chrome run on the actual Customer website showed slots without mobile overflow or JS errors, posted one `REQUESTED` appointment with HTTP 200, and navigated to bookings. Database readback showed exactly one Customer A visit in shop 1, state `REQUESTED`, token `0`. The first browser script's readback used a nonexistent `created_at` column; a separate read-only correction verified the row without repeating the booking POST.

Evidence: `qa/evidence/be8-v59-hosted-booking-before-fix-2026-12-30.json`, `qa/evidence/be8-v59-hosted-booking-2026-12-30.json`, `qa/evidence/be8-v59-hosted-browser-booking-2026-12-30.json`, `qa/evidence/be8-v59-slotfix-readiness-2026-12-30.json`.

## Admin logout

The Admin workspace routes did not render the shared header's Sign out control. A scoped control was added to the workspace desktop navigation and collapsible mobile navigation. It calls the existing logout command, which revokes the server session and clears client token/CSRF/workspace state, then redirects to `/login`. On command failure it retains the session and exposes the existing error for manual retry.

Focused Admin tests: **30 passed, 0 failed**; lint, typecheck and build passed. Only the existing Development Admin Slate app was deployed. App `26956000000011031`, deployment `26956000000011033`, new build **`26956000000012219`**, prior rollback build **`26956000000012217`**. Catalyst Node 22 build passed with zero npm audit vulnerabilities. Desktop Chrome: Sign out visible, `/auth/logout` 204, `/login` redirect. Mobile 390px Chrome: no overflow; opening Admin navigation exposed Sign out; `/auth/logout` 204 and redirect; direct `/admin/dashboard` navigation after logout returned `/login?next=%2Fadmin%2Fdashboard` with dashboard hidden. MFA challenge and verification also passed in these browser runs. Evidence: `qa/evidence/be8-v59-hosted-browser-admin-desktop-2026-12-30.json` and `qa/evidence/be8-v59-hosted-browser-2026-12-30.json`.

## Remaining acceptance

Focused disposable fixtures passed: **1 registration/OTP/auth integration test, 21 notification-policy tests, 4 mocked refund/settlement/email-worker integration tests**, zero failures or skips. These are local tests, not hosted provider delivery. Hosted aggregate readback after booking: one `REQUESTED` visit; two `REQUESTED` booking inbox rows `PENDING`; three invitation jobs in `REVIEW` (`INVITE`, `STAFF_JOINED`, `OWNER_JOINED`). Nothing was marked delivered.

No environment variable changed during either defect fix. Keep `EMAIL_PROVIDER=none`, `BOOKING_EMAIL_ENABLED=false`, `SPRING_FLYWAY_ENABLED=false`, existing DB/Redis/JWT values, and empty Razorpay credentials. Hosted registration/OTP and notification delivery need a reviewed capture-only provider implementation; the current production-profile fallback deliberately rejects delivery, and `EMAIL_PROVIDER=capture` is not currently supported. Hosted mocked payment/refund/settlement acceptance needs a verified non-sending provider fixture before any provider setting changes. Do not enable real dispatch or blind retry financial requests. AppSail application request logs and server-side query timings for the old 503 remain unavailable; the code-level cause is supported by source, round-trip measurements, query-count regression, and hosted recovery. Preserve all broader BE.8 and Production gates.
