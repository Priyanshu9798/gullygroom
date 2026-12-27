# Phase 09D: media and browser performance assessment

## Status and evidence boundary

**LOCAL ASSESSMENT COMPLETE; BROWSER PERFORMANCE PARTIAL.** Starting branch `feature/phase-09-performance-optimization`, HEAD `6a855d132d9f782c38804fd43e761ae38d13f843`. This phase changes documentation only. No media API, frontend code, storage provider, object, schema, cache header or retention policy changed. Option A caching remains selected. No hosted service was contacted.

## Browser baseline

Chrome and Edge executables are installed. Fresh isolated writable temporary profiles were tried with headless `about:blank`, without touching normal browser data or disabling sandboxing. Both returned exit `2147483651` with no DOM output. Chrome also reported a Crashpad profile access-denied error in the preceding Phase 09C check; this run's stderr ended with GPU persistent-cache file contention, repeated GPU-process exits and `FATAL: GPU process isn't usable`. `--disable-gpu` did not recover it. Browser routes, desktop/mobile, cold/warm cache, network requests, API/image transfer, duplicate images, LCP, CLS, main-thread work and decoding were **NOT TESTED**. No local browser performance improvement is claimed. A seeded local backend was not running. Phase 09C's entry-chunk reduction is build output, not browser bytes.

## Architecture and media classes

Source: `operations/MediaController.java`, `MediaLibrary.java`, `PhotoIngestion.java`, `PhotoDecoder.java`, `CloudinaryMedia.java`, `VerificationDocuments.java`, `DocumentVault.java`, `StratusDocumentStorage.java`; frontend `features/media/OptimizedImage.jsx` and `presets.js`. Metadata is in PostgreSQL `media_assets` and `shop_documents`; provider bytes are separate from database backups. Cloudinary is the configured *code path* for public salon images (actual hosted configuration unverified); Stratus is the server-only preferred private document provider, with encrypted legacy Cloudinary document read/delete support. No account-specific storage entitlement was verified.

| Kind | Visibility and scope | Limits and delivery |
| --- | --- | --- |
| COVER, GALLERY | Public only for active salon, ready object and current provider; owner upload | 5 MB, 6000 px edge, 20 MP; signed Cloudinary WebP width variants and JPEG fallback. |
| SERVICE | Public only for active service at active salon; owner upload | Same image limits; 320/640 candidate delivery. |
| BARBER, PORTFOLIO | Public only for active member at active salon; staff/owner membership upload | Same limits; BARBER square 128/256 delivery; PORTFOLIO wider variants. |
| AVATAR | Private to owning customer | Backend proxy JPEG, `private, no-store`; no public directory entry. |
| REVIEW | Private owner/reviewer evidence or published photo at active salon after visibility checks | Backend proxy JPEG, `no-store`; moderation evidence is admin-scoped. |
| Owner verification/identity documents | Private to owning salon and authorized administrator reviewer | JPEG/PNG/PDF up to 5 MB; AES-GCM ciphertext in Stratus, scanner/quarantine, `private, no-store` responses. No public signed URL. |
| Homepage imagery | Bundled static assets, not customer upload | Existing responsive WebP files. |

The image upload flow is server-mediated: authorization reserves a `PENDING` asset for five minutes, `finish` streams bounded bytes into a single-slot isolated decoder JVM, then the backend uploads normalized JPEG to Cloudinary and transactionally marks the row `READY`. It accepts JPEG/PNG/WebP still images, rejects animation and malformed containers, clamps dimensions and bytes, and rate limits grants. The decoder re-encodes JPEG, dropping ordinary EXIF metadata and using a white background for transparency; orientation fidelity needs a dedicated synthetic EXIF test before any broader policy claim. Cloudinary upload concurrency is two. Replacement retires the prior row. A five-minute scheduled sweep retires expired pending/invalid references and retries up to 20 deletions per run with backoff. These controls are source findings; no provider operation counts were measured.

Private document upload validates size/type and image/PDF structure, encrypts bytes with AES-GCM, stores ciphertext, scans/quarantines, and records uncertain upload states for reconciliation. Reads and deletion require owner or reviewer authorization. Signed public photo delivery is generated server-side for current visible metadata; private document bytes never use that path. Do not share-cache private responses or loosen signed URL/visibility semantics. Public review photos are also `no-store`; changing their freshness would require approval.

## Existing assets and local compression experiment

Each frontend has the same 16 image files byte-for-byte: four older JPEG sources (3,324,483 bytes total) and 12 WebP variants (522,298 bytes total), 3,846,781 bytes/source directory. The JPEG names were not referenced by source search and are not in the measured Vite output, but were retained because static search cannot prove disposal safety. Existing WebP: category 320 px 9,952–16,916 bytes; 640 px 26,254–46,548; 1024 px 52,544–96,088. Hero: 640 px 19,614; 1024 px 42,958; 1376 px 66,510. No AVIF, GIF, SVG, video or font asset was found in these image directories. `OptimizedImage` already uses `srcSet`, `sizes`, dimensions, async decoding, lazy loading by default and explicit high-priority eager loading for selected images. Fallback drops a failing responsive set for JPEG.

A disposable, deterministic Pillow 12.1 synthetic 1280x960 drawing (colored overlapping shapes, **not a photograph**) was encoded in memory. At 1280 px, JPEG quality 82 was 204,429 bytes / 3.6 ms encode / 5.2 ms decode; WebP quality 82 was 124,448 bytes / 162.8 ms / 25.7 ms; AVIF quality 65 was 55,435 bytes / 1,495.8 ms / 29.1 ms; optimized PNG was 86,730 bytes / 145.7 ms / 7.3 ms. At 640 px: JPEG 79,729, WebP 54,614, AVIF 46,821 and PNG 275,626 bytes. At 320 px: JPEG 31,193, WebP 24,582, AVIF 23,628 and PNG 116,762 bytes. A separate transparent synthetic drawing was also encoded; JPEG was excluded. These **single-run codec observations are not equal-visual-quality comparisons**, and synthetic compressibility was anomalous at some widths. They do not justify changing accepted formats or deploying an AVIF pipeline. Existing actual WebP assets and responsive selection are the stronger evidence for the current frontend.

## Storage, caching and recovery

Ready public directory data is read from PostgreSQL; Cloudinary transform URLs are generated from object key/version. No HEAD or provider download occurs for directory generation in source. Backend upload invokes one provider upload after decoding; delete invokes a provider destroy; review/avatar proxy reads fetch provider bytes. Repeated browser GETs, provider request charges, CDN hit rates, transformation counts and actual cache headers were not measured. Versioned URLs help replacement separation but immediate suspension/deletion still depends on the existing visibility and provider invalidation design; no immutable cache header was introduced.

The [backup strategy](backup-restore-strategy.md) and [recovery runbook](disaster-recovery-runbook.md) already state that PostgreSQL restoration does not restore Cloudinary/Stratus object bytes. An older DB may omit newer objects, point to deleted versions or revive older media metadata. Reconcile metadata, object/version existence and provider events with uploads and cleanup paused; never blindly delete or republish unmatched/private objects. Existing financial and session-recovery gates remain separate.

## Recommendation and limits

Keep existing Cloudinary photo delivery and encrypted Stratus private documents. Keep current responsive WebP/JPEG behavior and no-store private proxies. Use the [resource model](phase-09d-media-resource-budget.md) and [Phase 10 budget](phase-10-frontend-performance-budget.md) as planning estimates. A public-image pre-upload optimization, additional variants, AVIF, cache-header change or provider-native transformation policy requires a separate measured browser baseline and the approvals listed in the phase brief. Booking must remain independent of successful media transforms; future service extraction need not split media without measured coupling.

Any production image variant pipeline, storage architecture change, cache-policy change or private-document processing change requires separate approval.

Verification: asset dimensions/bytes and SHA-256 equality across apps; Pillow in-memory format experiment; source-level security/lifecycle review; `git diff --check`, `git diff --cached --check`, targeted sensitive-file scan. **Zero unique application test methods and zero repeated application test executions** in Phase 09D, because production code did not change. Phase 09C passing tests were not rerun. No backend package build was needed. Hosted security, observability, recovery, financial acceptance and performance gates remain deferred.
