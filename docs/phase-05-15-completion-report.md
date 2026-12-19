# GullyGroom 05.14 and 05.15 local release review

> Historical 626920a behavior. [05.15.13](phase-05-15-13-cloudinary-acceptance.md) supersedes the browser grant, upload protocol, provider controls and deployment gates below. Do not enable the old direct upload path.


Branch feature/phase-05-booking. No provider account, push, merge, hosted database operation, real payment or deployment was performed.

| Revision | Scope |
|---|---|
| f945672156418b7a38330a74385369778f2b6dd9 | Accepted 05.14 baseline |
| 0180119750476a6fb71c2f239ece227d7ab9bc74 | Media backend, V16, digest, Redis teardown and browser coverage |
| db6938e732c822da94d336a0b956750995e3b903 | Responsive assets and delivery, dashboard workflows, bundle boundaries and upload tests |
| 4e2fbc1a256f1389e701c57f93d39f35a934ffe7 | Public response redaction assertions |

## Build evidence

A local single-branch clone with no hardlinks and clean Git status packaged the backend at 0180119 using offline Maven. Docker built linux/amd64 with --no-cache --pull=false. The build checked JAR SHA-256 ecb4a94aaeb9553dc3c713047b85e91853b5376e85f1711bfedeb3d9b0cc893c. Image gullygroom-backend:phase515-0180119 has local ID sha256:c2784b2c8cbe9619f96638f47cf7afef4a04328c8045aff50b2aec7582925115. The saved combined.tar in the Windows temporary gg515 directory has SHA-256 8CC72D4B4313CD44AB591C0D20BBE58C4989F27C52942B29213D03DA6C683874. Keep a verified copy before cleanup. Subsequent backend changes are test-only. diagnostics/metrics.awk was already tracked and remains unchanged. Other local diagnostics, deployment metadata and credentials were excluded.

## Compatibility and scope

The only database delta is additive V16__managed_media.sql. No Cloudinary credentials are required for core operation. Existing preset references and old service binaries remain readable. Older clients must move service uploads to the grant API. No managed media bytes enter PostgreSQL. Review images remain a future extension because there is no authorized review target.

Explicit LOCAL_TIME business-hour and holiday mapping remains intact. Opening hours and shifts stay local. Appointments remain instants and IST rendering is unchanged. Media deadlines use instants. See the [05.14 acceptance evidence](phase-05-14-acceptance.md) and [historical review query](phase-05-14-hours-review.sql). Suspicious prior 5h30 shifts require owner confirmation.

All ten lint warnings involved Fast Refresh export boundaries. Presets, auth destinations, booking visibility and hours utilities moved into JS modules. Unused component-file exports were removed. No suppression was added.

## Release documents

* [Architecture and risks](phase-05-15-media-architecture.md)
* [Contract](phase-05-15-media-api-contract.md)
* [External provider gates](phase-05-15-provider-setup.md)
* [Performance](phase-05-15-performance-report.md)
* [Test protocol](phase-05-15-testing.md)
* [Deployment and rollback](phase-05-14-15-combined-deployment.md)

## Acceptance summary

101 backend and 92 frontend tests passed, including the original 184. ESLint and production build passed. Zero Netty listener failures recurred. Mobile medians were 91 performance, 2742 ms LCP and zero CLS. The 2500 ms LCP goal remains open. Keep real uploads gated until signed provider behavior, metadata removal and enforcement are verified. The deployment guide requires separate approval.

## Changed paths relative to f945672

~~~text
docs/phase-05-14-15-combined-deployment.md
docs/phase-05-15-completion-report.md
docs/phase-05-15-lighthouse.mjs
docs/phase-05-15-media-api-contract.md
docs/phase-05-15-media-architecture.md
docs/phase-05-15-performance-report.md
docs/phase-05-15-provider-setup.md
docs/phase-05-15-testing.md
gullygroom_backend/Dockerfile.zoho
gullygroom_backend/src/main/java/com/gullygroom/operations/CatalogController.java
gullygroom_backend/src/main/java/com/gullygroom/operations/CloudinaryMedia.java
gullygroom_backend/src/main/java/com/gullygroom/operations/MediaController.java
gullygroom_backend/src/main/java/com/gullygroom/operations/MediaLibrary.java
gullygroom_backend/src/main/java/com/gullygroom/operations/MediaProvider.java
gullygroom_backend/src/main/java/com/gullygroom/shop/ShopDtos.java
gullygroom_backend/src/main/java/com/gullygroom/shop/ShopPublicService.java
gullygroom_backend/src/main/resources/db/migration/V16__managed_media.sql
gullygroom_backend/src/test/browser/onboarding.cjs
gullygroom_backend/src/test/java/com/gullygroom/RedisIntegrationTest.java
gullygroom_backend/src/test/java/com/gullygroom/auth/AuthIntegrationTest.java
gullygroom_backend/src/test/java/com/gullygroom/auth/JwtAndRateLimitIntegrationTest.java
gullygroom_backend/src/test/java/com/gullygroom/operations/BookingBrowserTest.java
gullygroom_backend/src/test/java/com/gullygroom/operations/CloudinaryMediaTest.java
gullygroom_backend/src/test/java/com/gullygroom/operations/OnboardingBrowserTest.java
gullygroom_backend/src/test/java/com/gullygroom/operations/OperationsTest.java
gullygroom_frontend/src/App.jsx
gullygroom_frontend/src/assets/images/gents-1024.webp
gullygroom_frontend/src/assets/images/gents-320.webp
gullygroom_frontend/src/assets/images/gents-640.webp
gullygroom_frontend/src/assets/images/hero-1024.webp
gullygroom_frontend/src/assets/images/hero-1376.webp
gullygroom_frontend/src/assets/images/hero-640.webp
gullygroom_frontend/src/assets/images/ladies-1024.webp
gullygroom_frontend/src/assets/images/ladies-320.webp
gullygroom_frontend/src/assets/images/ladies-640.webp
gullygroom_frontend/src/assets/images/unisex-1024.webp
gullygroom_frontend/src/assets/images/unisex-320.webp
gullygroom_frontend/src/assets/images/unisex-640.webp
gullygroom_frontend/src/components/shared/shell.jsx
gullygroom_frontend/src/components/shared/ui.jsx
gullygroom_frontend/src/components/ui/button.jsx
gullygroom_frontend/src/features/auth/auth.jsx
gullygroom_frontend/src/features/auth/destinations.js
gullygroom_frontend/src/features/media/MediaEditor.jsx
gullygroom_frontend/src/features/media/OptimizedImage.jsx
gullygroom_frontend/src/features/media/presets.js
gullygroom_frontend/src/features/media/upload.js
gullygroom_frontend/src/features/operations/directory.jsx
gullygroom_frontend/src/features/operations/panels.jsx
gullygroom_frontend/src/features/operations/resources.jsx
gullygroom_frontend/src/features/public/catalog.jsx
gullygroom_frontend/src/features/public/home.jsx
gullygroom_frontend/src/features/workspace/BookingsChart.jsx
gullygroom_frontend/src/features/workspace/appointment.jsx
gullygroom_frontend/src/features/workspace/customer.jsx
gullygroom_frontend/src/features/workspace/hours.js
gullygroom_frontend/src/features/workspace/owner-parts.jsx
gullygroom_frontend/src/features/workspace/owner.jsx
gullygroom_frontend/src/features/workspace/staff.jsx
gullygroom_frontend/src/features/workspace/visibleBookings.js
gullygroom_frontend/src/lib/api/client.js
gullygroom_frontend/src/test/media.test.jsx
~~~
