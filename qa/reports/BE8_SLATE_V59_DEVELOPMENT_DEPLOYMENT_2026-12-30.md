# BE.8 Development Slate deployment — 30 December 2026

Both existing Catalyst Development Slate apps were deployed separately with `catalyst deploy slate <name> --project 75931000000070001`. The isolated worktree source has no frontend diff from `8fe3b27125224346444462d017c78f1e152417a3`. Catalyst built the uploaded source on Node 22; both builds succeeded and reported zero npm audit vulnerabilities. No backend, Cloudflare, domain, or Production change was made.

| Component | Slate app ID | Deployment ID | Current build ID | Previous rollback build ID | Verified local ZIP SHA-256 |
|---|---|---|---|---|---|
| Customer | `26956000000013012` | `26956000000013014` | `26956000000009155` | `26956000000014062` | `41A8F249A42520C68CC243619A478894F3D792333DA73F0D4CBB465321DEC554` |
| Admin | `26956000000011031` | `26956000000011033` | `26956000000012217` | `26956000000009153` | `A2D88C393424491FE35F729964B97EC6742DFBF3CA6AE6216C0C7B4DF8EE46E7` |

The local `dist` files matched both verified ZIPs byte for byte before deployment. Catalyst rebuilt from source; the build logs listed the expected `index-IDK7teRN.js` customer and `index-BQr1PqPW.js` admin assets. Both custom domains and both Slate origins served these JS files with HTTP 200 and JavaScript content type. The direct `onslate.in` origins still return SPA HTML for `/api/v1/*`, so authenticated use must stay on the existing custom domains and proxy.

Initial same-origin API checks after deployment returned JSON HTTP 503 on both domains. A bounded recheck then returned HTTP 200 JSON and `UP` readiness from the direct AppSail URL and both custom domains for three cycles. This is consistent with cold start, but the initial 503-to-200 sequence was observed at HTTP level only; browser retry behavior was not exercised. Evidence: `qa/evidence/slate-v59-hosted-smoke-2026-12-30.json` and `qa/evidence/slate-v59-backend-recheck-2026-12-30.json`.

Warm checks on both custom domains: `/api/v1/status`, `/api/v1/shops`, and `/api/v1/auth/csrf` returned HTTP 200 JSON; an XSRF cookie was present; `Access-Control-Allow-Origin` matched each requesting domain; unauthenticated `/api/v1/users/me` and `/api/v1/admin/mfa/status` returned HTTP 401 `application/problem+json`. Evidence: `qa/evidence/slate-v59-warm-api-2026-12-30.json`. This verifies route connectivity and unauthenticated denial, not authenticated flows or CSRF mutation protection.

**Outstanding acceptance:** The fresh V59 database has no provisioned synthetic Customer, Owner, Staff, or MFA Admin accounts. No authenticated role workflow, MFA challenge, logout redirect, refresh/session revocation, browser cold-start UI/manual retry, booking, payment, refund, settlement, or notification worker journey was executed during this deployment. Previous local 30/30 customer and 34/34 admin cold-start regressions remain valid for unchanged source, but they are not hosted browser evidence. Provider dispatch remains disabled as recorded in `BE8_APPSAIL_V59_DEPLOYMENT_EXECUTION_2026-12-30.md`; no real provider transaction was made. Keep the relevant master register items open until hosted synthetic acceptance is recorded.

**Next step:** Provision isolated synthetic four-role and fresh MFA Admin fixtures through a reviewed, secure Development-only procedure; then run connected browser workflows on both custom domains, including logout/session recovery and bounded 503 handling. Verify outbound provider controls before any financial or notification mutation. Preserve both previous Slate build IDs as rollback references.
