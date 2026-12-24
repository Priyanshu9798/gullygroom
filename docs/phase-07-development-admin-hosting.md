# Phase 07 Development admin hosting preparation

## Existing approved targets

Phase 06.2 records Catalyst Development project `75931000000070001`, AppSail service `gullygroom-backend`, and customer Slate site `gullygroom-frontend`. Reuse those targets only after verifying the current environment, source revision, backup/recovery state and AppSail health. The earlier hosted 503 windows remain unattributed. No new customer or backend hosting selection is needed.

## Separate admin boundary

The admin build is `gullygroom_admin/dist`; it must have a separate Development Slate application and hostname. Its `VITE_DATA_MODE=http`, `VITE_API_BASE_URL=/api/v1` and `VITE_ADMIN_APP=true` settings are build-time configuration, not access controls. The new admin hostname and identity gate are pending owner approval.

Before publishing the admin build, configure an upstream access gate requiring individual operator identities and MFA. Gate the HTML, static assets, SPA fallback and API proxy. Deny requests to the admin origin before reaching Slate when the gate is missing. Verify both direct admin-host requests and proxy bypass attempts from an ungated browser. Do not use a shared password or rely on a hidden URL.

Keep admin API authorization on the backend with `ROLE_ADMIN` checks. Route admin API traffic through the gated admin origin, enforce CSRF/session controls, and allow only the exact approved customer and admin HTTPS origins in CORS. CORS is a browser restriction; it does not replace the upstream gate or backend RBAC. Verify that a non-admin token is denied on every `/api/v1/admin/**` endpoint and that a logged-out request cannot reach admin content or APIs. Do not treat the existing account email verification flow as admin MFA.

## Release gates

1. Build and identify the exact customer, admin and backend artifacts; inspect the bundled API URL and source revision.
2. Confirm Development database backup and recovery, migration compatibility, AppSail health, and the unresolved 503 observation plan.
3. Prove upstream MFA and direct-origin denial for the admin site and its API proxy, then verify backend RBAC with customer, owner, staff and admin sessions.
4. Deploy only the approved Development artifacts. Run synthetic Razorpay test-mode, webhook, refund, dispute and settlement acceptance without real payouts.
5. Keep `DOCUMENT_STORAGE_ENABLED=false` until the existing private-document security gates pass. Keep Route payout execution disabled.

This document prepares the boundary; it does not assert that a new Slate app, MFA gate, credentials or Development deployment exists.
