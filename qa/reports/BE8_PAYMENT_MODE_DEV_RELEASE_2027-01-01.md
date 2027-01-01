# Razorpay mode separation — Development release, 1 January 2027

## Source and local verification

Local source commit `8a9c0041862fc134f141093b39fcd3ad4fb92399` changes only `RazorpayGateway`, `VisitPayments`, `RefundQueue`, Customer `Visits.jsx`, and two focused tests. `RAZORPAY_MODE` defaults to `test`; a matching `rzp_test_` key is required. `live` requires an explicit `RAZORPAY_MODE=live` and a matching `rzp_live_` key. Unknown/mismatched modes reject gateway calls and webhooks. `BOOKING_TEST_REFUNDS` cannot enable the live refund worker; `BOOKING_LIVE_REFUNDS_ENABLED` is separate and defaults false. Customer checkout no longer labels payments Test. No live key or transaction was used.

Focused backend mode tests: **3 passed, zero failures/skips** (`RazorpayModeTest` 2, `RefundQueueModeTest` 1). Customer Visits tests: **31 passed**. Customer production-mode build passed. Offline Maven packaging passed without a full suite rerun. The initial offline Maven command stopped before tests because its cache path was omitted; the corrected command passed.

| Artifact | Exact identity |
| --- | --- |
| Backend JAR | SHA-256 `D7702D5E1CCEEA2F36C899B3C4F69546C3427B39EE467896CBB8C69DEF1C69C9` |
| Linux amd64, Java 21, non-root image | `gullygroom-backend:be8-v60-payment-mode`, image ID `sha256:49903c318b9941622c27d32506a3a6d1998903f44acf4cfa03b5e024ed01f72b` |
| Saved Docker archive | `gullygroom_backend/gullygroom-backend-be8-v60-payment-mode.tar`, 194,999,808 bytes, SHA-256 `842FB4856569A48622284E518836A6208513A71E81599032275524D73E30D98F` |
| Customer local entry asset | `dist/assets/index-CQX5nJLV.js`; remote custom-domain asset returned 200 and lacks the old “Test checkout”/“· Test” strings |

The image reported Java 21.0.13.1, UID 999, expected JAR hash and source revision. A fresh vulnerability scan of this exact image remains pending; earlier scan evidence applies to the previous image only.

## Development deployment and acceptance

Catalyst Development AppSail service `75931000000070031` moved from deployment `75931000000154041` to `75931000000151011`. The first upload script stopped at an immediate metadata readback; a later read-only check found the new deployment. A DPAPI-protected predeployment configuration snapshot was saved at `%LOCALAPPDATA%\GullyGroom\backups\appsail-development-pre-payment-mode-20270101T063924Z.dpapi.txt`. A private exact comparison confirmed all **37 environment names and values** unchanged, including `neondb_v59`, `rzp_test_` key family, default Test Mode, no live-refund flag and no temporary test-refund flag. Direct readiness/status returned 200 after the known cold start. No Development live key was installed.

The existing Customer Slate app `gullygroom-frontend` was deployed independently. Catalyst returned app ID `26956000000013012`, deployment ID `26956000000013014`, successful build and live Slate URL. The Customer custom domain returned its new `index-CQX5nJLV.js` asset with HTTP 200. Customer and Admin custom-domain `/api/v1/status` each returned HTTP 200 JSON. Admin Slate was not deployed or changed.

Read-only Development DB and Razorpay Test Mode checks of existing synthetic visit `c68eda53-90ee-47a8-92ab-afb533bf6ae2` showed exactly one captured 300-paise payment, one processed 300-paise refund, attempts=1, and balanced CAPTURE and REFUND journals. The earlier REVIEW refund remains untouched. This proves persisted Test Mode state survived deployment; **a new browser payment/refund on this image has not been executed**, so full postrelease provider acceptance remains open. Mismatched mode/key and webhook denial were verified locally, not by altering hosted Development credentials. No provider mutation was made in this release check.

## Production variable allocation (40 maximum)

Current Development: **37/40**. Proposed Production with public Cloudinary media: retain the same 37 variable *names*, omit `EMAIL_TEST_RECIPIENT_ALLOWLIST` (**36**), add `RAZORPAY_MODE` and `BOOKING_LIVE_REFUNDS_ENABLED` (**38/40**). Replace every Development secret, endpoint, issuer, audience, sender, cookie and origin value with a separately protected Production value. The extra two slots are reserve, not authorization to enable another provider. If Production public media is not ready, omit the four Cloudinary credentials/preset names as well (**34/40**), and keep media delivery/ingestion disabled. Private Stratus documents and scanner remain disabled and require a separate variable-budget review before enablement.

### Exact manual configuration sequence — no change authorized yet

1. In the Production Catalyst console, verify the Production project/service ID, 40-variable cap, current variable names, previous deployment artifact, endpoint and health settings. Save an encrypted configuration snapshot. Do not copy the Development values or its `neondb_v59` target.
2. Verify the separate Production Neon branch/database/Flyway version, restore point and quota. Store Production `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` in the protected vault; validate checksum/pending migrations and rehearse an isolated encrypted restore before any migration approval.
3. Store separate Production `REDIS_HOST`, `REDIS_PASSWORD`, `SPRING_DATA_REDIS_USERNAME`, `SPRING_DATA_REDIS_SSL_ENABLED`, JWT private/public keys, issuer/audience, MFA/OTP/invitation encryption keys, `CORS_ALLOWED_ORIGINS`, `AUTH_COOKIE_*`, and approved Production Brevo sender/key. Do not paste secret values in chat or Git.
4. For the reviewed live release only, store Production `RAZORPAY_KEY_ID` (`rzp_live_` family), `RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET` securely and set `RAZORPAY_MODE=live`. Keep `BOOKING_LIVE_REFUNDS_ENABLED=false` until controlled refund acceptance; keep `BOOKING_TEST_REFUNDS` absent, `PAYMENTS_FULL_ONLINE_ENABLED=false`, `RAZORPAY_ROUTE_EXECUTION_ENABLED=false`, `DOCUMENT_STORAGE_ENABLED=false`. Live activation and a real transaction require separate approval.
5. Confirm the Production Cloudinary cloud/preset is distinct from Development before retaining `MEDIA_CLOUD`, `MEDIA_API_KEY`, `MEDIA_API_SECRET`, `MEDIA_SIGNED_PRESET`; otherwise omit those four names and leave media disabled. Remove the Development recipient allowlist name only after reviewing Production email queue and sender policy.
6. Pin and approve three separate artifacts and rollback references: this backend candidate after fresh scan and complete hosted acceptance, the Customer build, and the unchanged Admin build. Validate API JSON routing, session/CSRF, SPLIT quote, duplicate webhook, refund REVIEW and worker recovery before enabling real payments.

Production readiness remains **BLOCKED**. No Production deployment, settings change, live payment or paid infrastructure action occurred.
