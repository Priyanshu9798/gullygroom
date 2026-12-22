# Final delivery audit | 2026-12-22 | local source 11c19b3

This section supersedes the previous signing description and switch defaults. Earlier notes reflect previous builds; the controlled live delivery addendum below records the later five-request run.

## Controlled existing-asset delivery acceptance | PASS | 2026-12-22

The scope was one existing public-facing gallery image in cloud `g3d9ep5u`, public ID `gg_cdb02174-3dec-43b2-a0dc-7b8d63ebff91`, version `1797861318`, transformed to width 320. All five authorized CDN GETs were consumed. Results below were supplied by the operator; signed URLs and credentials were not recorded.

The local revision at inspection was `a75270e0d18517b448b721ef3de1912292515c29`. The existing `CloudinaryMedia.signedDelivery` signs the transformation and object name using the configured secret and does not include the version segment. The existing offline fixture generator compares delivery URLs with official Cloudinary Node SDK 2.9.0, using dummy configuration only. The runner reused the production signer. Maven reported BUILD SUCCESS, one test passed, zero failures, errors or skips. This validates tested local signing and live delivery behavior, not deployment identity or broader account policy.

For a separately resumed run, enter secrets locally using `Read-Host -AsSecureString` and convert only in process to environment variables; never put values in command history, a script, a report, or chat. Enter `MEDIA_CLOUD` and `MEDIA_API_KEY` the same way, verify the cloud name equals the approved value, and verify variable presence without printing values. Run the existing offline SDK comparison first. Generate two explicit authenticated URLs at `c_limit,f_jpg,q_auto:good,w_320` and `c_limit,f_webp,q_auto:good,w_320`, using `CloudinaryMedia.signedDelivery` and independently verify each against the existing SDK implementation. Keep generated URLs in memory and redact them from all output.

The bounded local runner is `CloudinaryDeliveryLiveAcceptance`. Its class name is excluded from ordinary Surefire `*Test` discovery, and it requires an explicit opt-in system property. The reported live run completed before this opt-in hardening. The command below documents how that runner would be deliberately invoked for a future separately authorized run; do not run it for this acceptance because the five-request authorization is exhausted:

~~~powershell
Set-Location .\gullygroom_backend
.\mvnw.cmd -o -ntp '-Dtest=CloudinaryDeliveryLiveAcceptance' '-Dgg.accept.cloudinary.delivery=true' test
~~~

This invokes only that JUnit class, uses the production `CloudinaryMedia.signedDelivery` method, checks the approved cloud and fixed asset/version, and has a hard five-request counter. Java HttpClient retries are not enabled and redirects are never followed. It prints sanitized summary rows, checks JPEG/WebP magic bytes, stops after unexpected success responses or redirects, and expects the final invalid-signature response to be 401, 403, or 404. The supplied results correspond to the completed one-time run; the opt-in hardening was added afterward and was not used to make further requests. No credentials or complete URLs were recorded here.

Issue at most one GET per row below, with retries disabled and redirects disabled. Record status, `Content-Type`, response byte count, elapsed time and `x-cld-error`; inspect bytes locally to confirm JPEG or WebP signatures. Stop immediately on a billing change, unexpected access-policy outcome, or unexpected transformation. The invalid-signature probe is the fifth and final request.

| Request | Expected result | Actual result |
|---|---|---|
| Signed JPEG; JPEG Accept | 200, `image/jpeg` | 200, JPEG, 12,794 bytes, 1,159 ms |
| Signed WebP; WebP Accept | 200, `image/webp` | 200, WebP, 10,006 bytes, 428 ms |
| Signed JPEG; Chrome Accept | 200, `image/jpeg` | 200, JPEG, 12,794 bytes, 23 ms |
| Signed WebP; Chrome Accept | 200, `image/webp` | 200, WebP, 10,006 bytes, 51 ms |
| Existing JPEG URL with deliberately invalid signature | Denied | 401; `x-cld-error: Unauthenticated access.` |

This is **existing-asset live delivery acceptance: PASS** for these exact signed transformations and response behaviors. It is not full provider acceptance. Upload restrictions, anonymous original denial, presets, account-wide access settings, metadata behavior, replacement, deletion/cleanup, cache invalidation, private-document acceptance and hosted deployment remain unaccepted. No upload, deletion, provider configuration change, database access, or new provider resource was in scope. The five-request authorization is exhausted.

## What explains the old URL

The supplied hosted 401 has the authenticated transformation c_limit,f_auto,q_auto:good,w_320. That exact form exists in da520b6 CloudinaryMedia.url. Both 78f170e and the starting local b8d1839 use explicit JPEG and WebP. Neither generates f_auto. No other runtime generator or frontend signature rewrite was located. Existing derivatives in several formats cannot identify the requesting application version.

The older backend also signed the versioned path. This is a reproducible defect independent of the requested format. With dummy cloud example, dummy signing fixture test-only, asset gg_example, version 123 and JPEG width 320, previous Java produced AdwnG76K. Official Cloudinary Node SDK 2.9.0 produced YD_lRVWH. Its lib/utils/index.js lines 844–870 build signature input from transformation and source without the version segment. Version 124 changes the delivered path and preserves the signature. The corrected implementation signs the same input with SHA-256, URL-safe base64 truncated to eight characters. Square crops also use the SDK's parameter order. Example transforms

- c_limit,f_jpg,q_auto:good,w_320
- c_limit,f_webp,q_auto:good,w_640
- c_fill,f_jpg,g_auto,h_256,q_auto:good,w_256
- c_fill,f_webp,g_auto,h_256,q_auto:good,w_256

The raw document path uses the object name only as signing input and stays backend-only. No new AVIF or automatic format. The grant signature already matched the SDK. This comparison cannot establish the deployed cause without a sanitized response trace and deploy identity.

Offline reproduction from gullygroom_backend with the official cloudinary@2.9.0 package available on NODE_PATH. The generator uses dummy configuration only and does not submit requests.

~~~powershell
$actual = node src/test/browser/cloudinary-vectors.cjs
if ($LASTEXITCODE) { throw "SDK vector generation failed" }
$expected = Get-Content src/test/resources/media/cloudinary-vectors.json
if (Compare-Object $expected $actual -SyncWindow 0) { throw "SDK vectors differ" }
.\mvnw.cmd -o -ntp '-Dtest=CloudinaryMediaTest' test
~~~

## Generator and consumer inventory

- CloudinaryMedia.signedDelivery constructs authenticated paths. variants and delivery generate only public-facing COVER, GALLERY, SERVICE, BARBER and PORTFOLIO variants. MediaLibrary.item, covers and directory expose approved sources. ShopPublicService and ShopDtos carry the batched cover map and typed metadata.
- lib/api/client.js maps covers. Public catalog.jsx reads discovery, detail and public-media queries with 60 s list/detail and 120 s public media freshness. An already mounted observer can retain old data longer. Cache age alone does not prove which server supplied the URL. The previous editor invalidated media, public-media, shops and public-reviews but omitted the separate shop detail cache. Test 848570e reproduced a retained detail record after removal. Cover mutations now invalidate shop as well. This explains one possible stale selection within an existing session, without attributing the hosted incident. No client-side f_auto generator was found.
- Shared Photo, operations/directory.jsx, MediaEditor and OptimizedImage select existing URLs unchanged. Photo now delegates terminal failure to OptimizedImage, so changing just a fallback signature resets the old failure. One JPEG attempt follows WebP failure when different. Keep six-photo expansion, reserved layouts, lazy and priority loading. The legacy service PNG still uses the authorized active service path. Home and media/presets.js use bundled files.
- MediaEditor private avatar and review previews load authorized blobs. Public VisitReview.jsx uses the visibility-checked review photo route. MediaLibrary.avatar, evidence and publishedPhoto recheck permissions before provider retrieval. VerificationDocuments and DocumentVault stay separate from public photo delivery.
- The supplied worker returns API responses with no-store. An old backend, old response retained in an open session, or a different deployed frontend remain possibilities. No current deployed image digest, version marker or contemporaneous API response was available. In a separately authorized inspection compare the revision meta tag, image label and startup line. Compare only format, width, version and asset identity within the raw API body and the selected image, without retaining signed URLs or credentials. A fresh API response carrying f_auto implicates its producer or upstream cache. An explicit fresh response alongside an old browser selection warrants tracing retained client data and the loaded bundle.

## Capability policy

MEDIA_DELIVERY_ENABLED now defaults to true only with locally valid cloud, key and secret. Explicit false stops new URL issuance and authorized byte retrieval. MEDIA_INGESTION_ENABLED remains false by default and also requires the signed preset. MEDIA_CLEANUP_ENABLED retains its legacy ingestion fallback when omitted. Set all three explicitly. For a future delivery-only rollout use false for ingestion, true for delivery and false for cleanup. Anyone previously relying on ingestion=false to hide all images must set delivery=false explicitly. No settings were changed remotely.

The owner reports two matched READY public photos on active salons, a cover and gallery. This supersedes the previous unknown ownership note for those two only. It says nothing about anonymous reachability of private originals. Nonempty or malformed access_control now prevents provider result acceptance. A provider can have stored bytes before returning that response. The application cannot revoke anonymous provider grants independently of provider settings. Keep ingestion off until original access, preset restrictions, and unauthorized access have been tested in isolated staging. Never use the production account for that run.

## Finish diagnostics

The original decoder returned exit 2 for every throwable. The parent also classified an empty result, nonzero exit, exchange timeout and oversized JPEG alike. The controller and provider verification emitted generic business-rule errors. New problem responses reuse CorrelationIdFilter and GlobalExceptionHandler. The upload XHR now preserves Content-Type, X-Correlation-ID and Retry-After. The editor displays a bounded diagnostic code and safe correlation reference. No provider error payload, image bytes or signed fields are included.

|Status|Code|Meaning|
|---|---|---|
|422|PHOTO_INPUT_LIMIT|Declared or actual input exceeds limit|
|422|PHOTO_BODY_INVALID|Encoded, incomplete, interrupted or expired upload body|
|422|PHOTO_MALFORMED|Empty, truncated or undecodable image|
|422|PHOTO_CONTAINER|Unrecognized container|
|422|PHOTO_ANIMATED|Animation or multi-picture markers|
|422|PHOTO_DIMENSIONS|Pixel or edge limit|
|422|PHOTO_OUTPUT_LIMIT|Normalized JPEG exceeds limit|
|422|PHOTO_PROVIDER_INVALID|Returned asset fails the library verification contract|
|503|PHOTO_DECODER_TIMEOUT|Child exchange or termination exceeds the bound|
|503|PHOTO_DECODER_UNAVAILABLE|JVM launch, pipe, interruption, missing output or unexpected child failure|
|503|PHOTO_PROCESSOR_BUSY|Single admission slot in use|
|503|PHOTO_PROVIDER_UNAVAILABLE|Provider transport, response parsing or provider-side contract failure|

The generic business rule on an invalid salon destination is reached during target validation. Normal tickets already carry a validated destination. Admission failures, expired grants, competing finish attempts, denied roles and unavailable storage remain distinct. Edge rejections may precede Spring. A 200 ticket does not validate uploaded bytes. The deployed 422 cannot be classified retroactively without its correlation and stage evidence. Local valid synthetic inputs succeeded.

## Prior policy and evidence

# Targeted media acceptance | BLOCKED for hosted use

This section supersedes the earlier single-switch and missing-document notes below. No provider changes were made.

## Capability rollout

CloudinaryMedia.java 36–42 separates configured credentials, upload admission (credentials, valid signed preset and MEDIA_INGESTION_ENABLED), MEDIA_DELIVERY_ENABLED and MEDIA_CLEANUP_ENABLED. At that earlier revision both settings inherited ingestion. The updated delivery default above supersedes this. Set all three explicitly on every replica. For read-only delivery use false, true, false respectively. Enable cleanup separately only after reviewing pending deletion rows and authorizing removal. A rollout must drain old replicas because switches are resolved on startup. Local configuration readiness does not probe provider health.

MediaLibrary.java 140–256 checks ownership before finishing. An already READY ticket returns the existing result. Disabling upload rejects new grants and outstanding completion before consumption. Claimed work rechecks before upload and finalization. A failed claim retires the new object, preserving the old READY item. Deletion is still available for privacy. Remote cleanup waits for its own switch. Disabling delivery stops new issuance and private byte retrieval, without revoking prior public CDN links.

## Provider policy and staging prerequisites

| Kind | Allowed delivery |
|---|---|
| COVER | Published salon only, direct signed public variants. Recommend 1280–1920 px wide. |
| GALLERY | Active salon, direct signed variants. Recommend 1280 px wide. |
| SERVICE | Active salon and service. Recommend 640 px wide. Legacy PNG remains readable. |
| BARBER | Active linked staff. Recommend a 256 px minimum short side for square crops. |
| PORTFOLIO | Active linked staff. Recommend 1280 px wide. |
| AVATAR | Owner only via private backend response. Recommend 256 px short side. |
| REVIEW | Recheck publication, fraud and ownership or moderation eligibility on backend reads. No provider URL. |
| Verification | Separate encrypted authenticated raw objects. No public variant. See below. |

These are recommendations, not upload thresholds. Public transformation signatures have no application expiry. Suspension or deactivation suppresses new public listings. Previously copied CDN URLs may continue working. Removal, replacement and archival schedule destruction with invalidate=true when cleanup is enabled. Neither purge timing nor copies already downloaded can be guaranteed. Do not delete assets to handle reversible suspension.

Only production is known. Neither dimensions nor missing tags classify the two anonymously accessible assets. An authorized operator should match exact public ID, resource type, version and cloud to media_assets.provider/object_key/asset_version, then verify kind, actor, target, current state and owning entity. Check shop_documents separately. Report only counts and classification. Keep unmatched files unclassified. No account access or production deletion attempted.

Proposal for the isolated environment and later separately approved rollout

1. Use a dedicated signed image preset, authenticated type, overwrite off, no anonymous access_control, no incoming or eager transformations for private assets. Restrict photo formats to normalized JPEG. Disable unused unsigned presets after inventory and testing. Block public original delivery. Enable strict transformations only after verifying exact signed delivery paths. Never authorize client-side provider grants. Verify access controls in the returned resource and independently with the [Cloudinary Admin API](https://cloudinary.com/documentation/admin_api).
2. Do not share the image preset with document storage. Require authenticated raw delivery with no anonymous rules. Keep DOCUMENT_STORAGE_ENABLED=false until access, retention, encryption, storage retrieval and cleanup have separate acceptance. No provider-side switch substitutes for the server's size, content and ownership checks.
3. Synthetic execution is approved only on separately provisioned staging. Use a dedicated shell with protected MEDIA_CLOUD, MEDIA_API_KEY, MEDIA_API_SECRET, MEDIA_SIGNED_PRESET=gullygroom_staging_signed, GG_PRODUCTION_CLOUD (name only), GG_APPROVED_STAGING_CLOUD=approved:<isolated-cloud-name> and GG_SYNTHETIC_LEDGER_DIR outside the checkout with restricted access. Never load production credentials. Confirm the cloud names independently. Run from gullygroom_backend only after those conditions hold.

~~~powershell
.\mvnw.cmd -o -ntp '-Dgg.accept.cloudinary=true' '-Dtest=CloudinaryStagingAcceptance' test
~~~

The harness reserves exact UUID-based IDs and checks versions before cleanup. Preserve each external ledger until absence is confirmed. No prefix operations. Prior missing IDs, CDN purge, live replacement, original privacy, signed delivery and decoded dimensions remain unverified. A limited listing cannot prove absence.

## Private documents

V28 adds fields to shop_documents, an empty document_verification_reviewers permission table and document_verification_events. Legacy rows stay inaccessible. No implicit reviewer, mandatory category, Aadhaar requirement, automatic suspension or automatic physical deletion. An active ADMIN requires a separate reviewer row. Provision that only via an approved administrative process. Owners are checked against the current salon on each operation.

Owner routes use /api/v1/owner/shops/{shop}/documents. POST a binary JPEG, PNG or PDF with category and optional replace UUID. GET lists metadata, GET /{id} returns a bounded private no-store attachment, DELETE /{id} revokes access. The admin namespace provides authorized listing, retrieval and POST /{id}/decision?decision=APPROVED or REJECTED. Downloads recheck permission and state after I/O. All documents must scan CLEAN before download or decision. Clean replacements retire the old row. Audit history survives revocation. Re-upload after scanner recovery. Reconcile incomplete or ambiguous storage writes by exact ID before any separately approved cleanup.

DOCUMENT_AES_KEY_BASE64 must represent 32 independently generated random bytes managed outside Git. Back up the key securely before enabling storage. Each ciphertext uses AES-GCM and binds the object name. No key rotation or historical re-encryption workflow is certified. DOCUMENT_RETENTION_DAYS is unset by default. When explicitly configured positive it bounds access for new uploads. Physical purge, audit retention, legal holds and key lifecycle still require decisions. Mocks create no remote documents.

VerificationDocuments.java 57–95 enforces an eight-second scanner deadline and one scan at a time. Missing scanner means UNAVAILABLE. Errors/timeouts mean FAILED. INFECTED, FAILED, PENDING and UNAVAILABLE remain quarantined. Image bytes pass the isolated decoder. PDF structure checks are preliminary, not a full PDF parser or malware detection. No verified scanner exists. Before enabling documents validate PDF handling and scan integration with a vetted parser, bounded resources and protective fail-closed behavior.

[ClamAV requirements](https://docs.clamav.net/Introduction.html) recommend 3–4 GiB RAM for constrained servers, above the existing 2048 MB allocation. Evaluate a separately isolated scanner with local authenticated transport, signature freshness checks and size/time limits. [Clamd TCP does not authenticate clients](https://docs.clamav.net/manual/Usage/Scanning.html). No installation, paid service or new production process was created.

## Earlier evidence

# Phase 06.2 media acceptance

D02 b9b559f signs one JPEG at the smallest configured width per kind and WebP at larger widths. No f_auto or AVIF. Version and transform remain part of the signed path. Private avatar and review bytes still travel through controlled endpoints. Compact fallback trades resolution for compatibility. D03 ec0cf47 recognizes the explicit JPEG, removes srcSet on retry, skips retry if that JPEG already failed and resets on changed URLs. See [browser results](frontend-acceptance.md).

The adapter still requires provider.enabled() for delivery and upload. Setting MEDIA_INGESTION_ENABLED=false prevents generating these hosted variants too. Do not assume that disabling ingestion preserves uploaded previews. No change to the access gate. Built-in placeholders remain available. No independent owner profile type exists in MediaLibrary.Kind. The seven types are COVER, GALLERY, BARBER, PORTFOLIO, SERVICE, AVATAR and REVIEW.

Limits remain 5,000,000 bytes, edge 6000 and 20 million pixels. PhotoDecoder enforces the container and dimensions before re-encoding. See PhotoIngestionTest, mediaRejectsUntrustedOrExpiredUploads, mediaGalleryIsScopedAndOrdered, mediaReplacementPreservesOldUntilVerifiedAndRetriesDeletion, mediaStaffServiceAndPrivateAvatar and review reservation tests. Production provider acceptance is open.

A prior optional CloudinaryStagingAcceptance report recorded Synthetic cleanup incomplete. Its finally block could mask a prior failure. 48a712a preserves the fixed stage name in that error. No approved staging cloud or API credentials supplied to this shell. No live attempt made. Obtain explicit scope, reconcile existing synthetic IDs privately and run only against the approved staging preset with protected MEDIA_CLOUD, MEDIA_API_KEY, MEDIA_API_SECRET, MEDIA_SIGNED_PRESET and GG_APPROVED_STAGING_CLOUD. From backend run .\mvnw.cmd -ntp -Dgg.accept.cloudinary=true -Dtest=CloudinaryStagingAcceptance test (quote each -D option in PowerShell). Require original denial, signed JPEG and WebP, metadata and replay assertions and confirmed cleanup. Never treat the ordinary Maven suite as provider acceptance.

D04 verificationMetadataIsNotMedia passed on PG18.7. An inserted document UUID, category and key are absent from public directory, detail and media responses. Another customer and another salon owner could neither resolve that UUID via avatar nor delete it via media. No provider calls for those actions. The storage key was unchanged. No positive private-document service was found.

## R1–R4 follow-up

Development MEDIA_INGESTION_ENABLED=true is a Spring application switch. CloudinaryMedia.enabled also requires valid configuration. MediaController issues a ticket containing only ID and expiry. MediaLibrary.authorize checks ownership, format, declared bytes, capacity, replacement and actor rate (default 30 grants/hour). finish checks actor and state, atomically claims the ticket and invokes PhotoIngestion and PhotoDecoder before server-side signing. CloudinaryMedia.upload sends normalized JPEG with authenticated delivery, overwrite=false and a generated ID. No public direct grant endpoint found. This flag alone proves neither an unsigned preset nor a validation bypass. Provider preset configuration, unsigned alternatives and direct storage consumption outside the app are unverified. Prior optional cleanup failure alone does not establish an orphan.

If approved, change only MEDIA_INGESTION_ENABLED from true to false on the existing service. Preserve all other values. This also suppresses uploaded public variants, avatar retrieval and cleanup while disabled. Verify placeholders and readiness before reopening. Reactivation requires separate authorization following provider acceptance, review backlog before resuming cleanup. Do not disable a provider preset on inference alone.

Read-only count of hosted media_assets.object_key matching historical gg_accept_ plus UUID form was zero. The prior retained report had no recoverable synthetic IDs. The harness bypasses database records. No conclusion possible about remaining originals, derivatives or CDN copies. Never delete from that pattern. New harness requires an external protected GG_SYNTHETIC_LEDGER_DIR, approval marker GG_APPROVED_STAGING_CLOUD and MEDIA_CLOUD, MEDIA_API_KEY, MEDIA_API_SECRET, MEDIA_SIGNED_PRESET. The account must be authorized for exact-resource read access. Never recover credentials from hosted settings. See [Admin API](https://cloudinary.com/documentation/admin_api). No live run authorized with a usable staging credential set.

New per-run ledger records planned IDs before submission and versions after confirmation. Destroy only matching created versions, verify absence, recheck before at most one retry. No prefix listing or deletion. A version change or unverifiable response stops cleanup for manual review. Exact-ID verification and deletion are separate calls, so exclusive control of synthetic IDs remains necessary. Provider origin absence does not certify CDN purge. Signed transform acceptance also checks invalid signature denial, browser-style Accept, JPEG and WebP decoding and all cover widths. AVIF outside contract. Real provider browser, replacement and cache evidence remain open.

Positive verification document workflow remains blocked. V3 shop_documents and ShopDocumentRepository define metadata only. No approved private storage target, upload contract, authorized review policy, retention or revocation lifecycle was located. Do not repurpose the public media library for identity documents.
