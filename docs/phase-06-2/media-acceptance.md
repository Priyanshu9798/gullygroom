# Targeted media acceptance | BLOCKED for hosted use

This section supersedes the earlier single-switch and missing-document notes below. No provider changes were made.

## Capability rollout

CloudinaryMedia.java 36–42 separates configured credentials, upload admission (credentials, valid signed preset and MEDIA_INGESTION_ENABLED), MEDIA_DELIVERY_ENABLED and MEDIA_CLEANUP_ENABLED. Both new settings inherit ingestion when omitted. Set all three explicitly on every replica. For read-only delivery use false, true, false respectively. Enable cleanup separately only after reviewing pending deletion rows and authorizing removal. A rollout must drain old replicas because switches are resolved on startup. Local configuration readiness does not probe provider health.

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
