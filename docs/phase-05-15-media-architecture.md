# Managed photo architecture

> Historical 626920a behavior. [05.15.13](phase-05-15-13-cloudinary-acceptance.md) supersedes the browser grant, upload protocol, provider controls and deployment gates below. Do not enable the old direct upload path.


React requests an authenticated grant, sends multipart data straight to Cloudinary and asks Spring to verify the resulting object. No upload bytes pass through Spring or into new database rows. V16 adds media_assets, including the actor, shop, target, UUID, provider namespace, version, dimensions, bytes, order, state and retry timestamps. Legacy service image reads remain available. The former HTTP binary write endpoint returns 410. Existing salons can continue using presets.

MediaProvider isolates grants, inspection, rendition URLs, private reads and deletion. CloudinaryMedia creates its HTTP client on first use. Connect and request limits are 3 and 8 seconds. The delayed cleanup worker runs separately. Neither startup nor booking readiness queries the provider. Missing configuration disables uploads and leaves booking intact. An outage with configured credentials can still cause broken thumbnails or failed uploads.

## Security and consistency

* A five-minute pending grant has a random immutable key. The browser receives no API secret. Signed fields bind the preset, key, authenticated delivery and overwrite policy. The client checks size, magic and dimensions in the first 256 KiB before preview. Some valid files with large metadata may need re-exporting.
* Only inspection against a fixed provider origin establishes decoded type, key, dimensions, size and version. The application limits each grant to five inspections. It checks access before inspection and again inside the final write transaction. No salon lock spans provider I/O. Actor and salon locks serialize quota decisions. Replacement retires the previous row in the same transaction. A repeated ready finish returns the existing item.
* Count quotas bound retained media in conjunction with byte limits. Temporary replacement uploads and delayed deletions consume additional provider capacity. Provider-side limits and alerts are essential. Metadata validation cannot prevent excessive decoding at the provider, prove all uploaded files harmless or enforce a hard invoice cap.
* Public discovery requires an active salon and active associated resources. Signed public renditions are shareable bearer links. Unpublishing stops discovery but cannot revoke copies. Customer avatars use an authenticated owner-only 256 px JPEG endpoint with private no-store and short-lived browser blob URLs. No public avatar rendition is returned.
* Expired pending uploads, removals, replacements and archived resources enter DELETING. A grace interval reduces late-upload races. Each sweep claims up to 20 jobs with skip locked and a three-minute lease. Failure retries after attempts squared minutes, capped at one day. Success or absence leaves a DELETED tombstone. Monitor backlog and periodically reconcile provider inventory against keys, including very late completions and obsolete provider namespaces. Tombstone retention needs an operational policy.
* Future reviews need a real review ownership and publication rule, a new kind constraint, target checks, removal handling and tests. No arbitrary attachment endpoint exists.

## Alternatives and migration

[Cloudinary](https://cloudinary.com/documentation/upload_images) combines signed uploads, inspection and versioned transformation delivery. [ImageKit](https://imagekit.io/plans/) also offers optimized delivery and client uploads but needs its own signing, verification and invalidation adapter. [R2](https://developers.cloudflare.com/r2/pricing/) separates object storage and operations from [Cloudflare Images](https://developers.cloudflare.com/images/pricing/) transformation charges. It would require additional validation and private delivery controls. Cloudinary minimizes initial integration work.

For migration, retain the old credentials and adapter, copy originals through an authorized offline process, re-verify, atomically change provider/key/version and regenerate URLs. Reconcile counts before retiring prior objects. Changing MEDIA_CLOUD alone hides old media and strands cleanup. Never migrate signed delivery links as object identities.
