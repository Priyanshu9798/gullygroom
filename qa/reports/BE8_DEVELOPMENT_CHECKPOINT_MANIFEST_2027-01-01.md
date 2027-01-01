# BE.8 Development checkpoint manifest — 1 January 2027

## Frozen source and deployments

| Component | Identity |
| --- | --- |
| Git source | `8a9c0041862fc134f141093b39fcd3ad4fb92399`, local verified payment-mode source; checkpoint branch contains only documentation/evidence additions after this application commit |
| Backend | Catalyst Development AppSail service `75931000000070031`, deployment `75931000000151011`, `neondb_v59`, V60, Test Mode, 37/40 variables, refund dispatch flag absent after contained restart |
| Backend archive | `gullygroom_backend/gullygroom-backend-be8-v60-payment-mode.tar`; 194,999,808 bytes; SHA-256 `842FB4856569A48622284E518836A6208513A71E81599032275524D73E30D98F`; image ID `sha256:49903c318b9941622c27d32506a3a6d1998903f44acf4cfa03b5e024ed01f72b` |
| Customer Slate | Existing Development app `26956000000013012`, deployment `26956000000013014`; current bundle `index-CQX5nJLV.js` |
| Admin Slate | Unchanged by payment-mode release; last recorded build `26956000000013057`, current console revision requires readback before a Production decision |
| Proxy | Existing Customer/Admin custom domains and Cloudflare Worker preserved; Worker source/rollback revision still outstanding |

The exact archive remains **local**, outside Git. Do not push a Docker archive, plaintext dump, DPAPI vault, cloud credential, provider payload or generated Catalyst configuration. The older `gullygroom-backend-be8-v60-owner-auth.tar` and `gullygroom-backend-be8-v60-refund-diag.tar` remain local rollback references; the latter lacks the later Owner authorization fix. Protected AppSail configuration snapshots and encrypted database backups remain under `%LOCALAPPDATA%\GullyGroom\backups\`, separate from this repository. The current Production branch/database was neither accessed nor changed.

## Verification retained

- Fresh hosted synthetic Razorpay Test Mode SPLIT checkout: one captured 300-paise payment; cancellation produced one processed 300-paise refund, attempts=1, balanced CAPTURE and REFUND journals. Earlier REVIEW refund unchanged. Temporary `BOOKING_TEST_REFUNDS` was removed, running Development service restarted, and readiness/API JSON recovered to 200.
- Focused payment-mode tests: 3 backend tests and 31 Customer component tests passed. Prior accepted regression and browser evidence was reused, not repeated. Remaining route, booking-load and Production gates stay open in the 63-row register.
- Exact saved image offline Trivy scan: 0 critical/high, 45 medium, 13 low OS findings, no Java findings. Local report `.release-be8/scan/be8-v60-payment-mode-trivy.json` SHA-256 `256DE12D6E78A58DCE5E66C2C1663C19ED5A755F73DB54FB2B589FDA38EF2A94`. The cached vulnerability database needs refresh and medium/low review before Production.

Source reports: `qa/reports/BE8_OWNER_DIGEST_AUTH_DEVELOPMENT_RELEASE_2026-12-31.md`, `qa/reports/BE8_PAYMENT_MODE_DEV_RELEASE_2027-01-01.md`, `qa/reports/BE8_PAYMENT_MODE_FRESH_ACCEPTANCE_2027-01-01.md`, `qa/reports/BE8_SPLIT_PRODUCTION_DEPLOYMENT_RUNBOOK_2027-01-01.md`. The master outstanding register is `docs/gullygroom-master-outstanding-work.csv`. Detailed QA JSON, security scan JSON and protected backup/configuration files remain local; this manifest records their identities without publishing secrets or personal test payloads.

**Production status:** blocked. FULL_ONLINE, Route payouts and private documents remain deferred. This Git checkpoint does not approve a Production migration, deployment or live provider transaction.
