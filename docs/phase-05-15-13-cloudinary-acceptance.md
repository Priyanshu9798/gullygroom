# Phase 05.15.13 — Cloudinary security review

**Live acceptance pending.** Baseline 626920a755236ae4f6b9e7cea335a979fb284719. Application revision 8b22b5b268e8d4ae97833f91b26b1fc5833891ed. No account access, real credentials, upload, external cleanup or dashboard change occurred during this review. No migration or change to booking, authentication, calendar mapping or readiness.

## Findings

The prior CloudinaryMedia.grant and MediaLibrary.authorize returned signed provider fields to the browser. The React upload helper supplied the file. The server inspected authenticated assets only after storage. Its size, format and dimension checks protected attachment but could not constrain the bytes a grant holder sent. It did not reject animation. A five-minute application deadline, even with a backdated provider timestamp, did not make a signature single use.

| Control | Documented behavior and decision |
|---|---|
| Signing | [Cloudinary authentication signatures](https://cloudinary.com/documentation/authentication_signatures) omit the file and resource type. The standard timestamp window is one hour. The adapter uses SHA-256 over sorted signed parameters plus secret. A deterministic offline vector matched. Cloudinary also accepts SHA-1 by default. Ask Cloudinary support for SHA-256-only validation if required across the environment. |
| Formats and sources | [Upload reference](https://cloudinary.com/documentation/image_upload_api_reference) supports allowed_formats and overwrite=false. A format conversion option may convert disallowed inputs. Avoid that option. [Upload sources](https://cloudinary.com/documentation/upload_parameters) include HTTP URLs. Restricting fetch delivery does not prove URL upload is blocked. No browser receives provider credentials or signature fields. The backend sends only a JPEG file to the fixed image endpoint. |
| Presets and limits | [Signed preset precedence](https://cloudinary.com/documentation/upload_presets) permits request overrides and merging of transformations. No documented preset combination was established that binds all requested source, endpoint, byte, decoded pixel, edge and frame limits before ingestion. Reported account caps of 10 MB, 25 MP, 50 MP across frames, 100 MB video and 10 MB raw are too permissive. These were supplied by the operator, not independently checked. |
| Delivery | [Authenticated delivery and Strict Transformations](https://cloudinary.com/documentation/control_access_to_media) support exact signed transformations. [URL signatures](https://cloudinary.com/documentation/delivery_url_signatures) cover the path including transformation, version and public ID. The adapter signs the actual path with SHA-256 and emits eight URL-safe characters. Public variants are bearer links and can be shared. Strict mode does not expire them. No customer avatar URLs are returned. |
| Metadata | [Transformation behavior](https://cloudinary.com/documentation/image_optimization) normally removes most metadata but has exceptions. The backend discards the source metadata by drawing the decoded raster onto a new image and encoding it without source metadata. The live gate separately tests a tagged synthetic original and checks the resulting JPEG for EXIF and GPS evidence. No provider behavior has been certified by local tests. |

No attempts were made against live raw/video endpoints or external URL sources. Application enforcement does not depend on how those endpoints respond. Server compromise, an independently exposed unsigned preset or a previously issued browser grant would be outside that boundary.

## Replacement contract and limits

1. Authenticated POST /api/v1/media retains kind, shop, target, format, bytes and optional replace. It now returns **only id and expires**. All clients must update together. GET /media still returns the current limits under the same API prefix.
2. Within five minutes POST the actual file bytes as application/octet-stream to /api/v1/media/{id}/finish. Use the existing bearer, CSRF and origin rules. No JSON URL, provider location, alternate resource type or multipart form. Nginx changes the body ceiling only on this route. Standard buffering may use ephemeral temporary space. Do not cache bodies or log payloads.
3. The owner-bound database row is atomically claimed once using V16 inspections. Ready replays return the same item without a second write. A conflicting pending replay fails. Refresh after a lost response. A failed claim requires a fresh ticket. The prior photo remains until successful replacement. Expired rows and abandoned objects use the existing cleanup queue. A cancelled request may have already committed.
4. Server limits are 5,000,000 bytes on both input and output, 20,000,000 pixels and 6000 px per edge. Configuration can reduce these caps. The application accepts JPEG, PNG and WebP only. It rejects animated containers and multi-picture JPEG markers, malformed data, arbitrary URLs and unsupported formats. A separate Java process with a filtered environment, one active processor, 256 MiB Java heap, ten-second exchange timeout and one concurrent decoder per instance checks dimensions and fully decodes the image. TwelveMonkeys imageio-webp 3.15.3 supplies WebP decoding. No original reaches the provider.
5. All accepted uploads become still JPEGs. Transparency becomes white. Quality, color and EXIF orientation may change. A visually valid file can be rejected if decoding exceeds the deadline or the normalized result is too large. Process isolation is a resource guard, not an OS sandbox. Native memory, concurrent server load, large progressive images and orientation on actual phones need staging review. The server now handles upload bandwidth and CPU.
6. Two concurrent outbound uploads per instance, three-second connection and eight-second request timeouts, no HTTP redirects. A random immutable key, authenticated type, overwrite=false and JPEG restriction are signed only inside the server. The adapter validates the direct HTTPS response including identity, type, format, byte count and version. Normal uploads consume zero Admin API lookups against the reported 500/hour quota. Retain the existing actor rate, salon quotas and cleanup monitoring. No provider request runs during startup.
7. Existing GET /api/v1/media/{id}/avatar verifies ownership and serves a private no-store JPEG. Public media excludes avatars. Keep all API responses out of shared caches. The browser needs no upload CORS permission for api.cloudinary.com. Allow images from res.cloudinary.com and blob previews. Never expose the API secret in VITE settings.

## Required account review before live acceptance

* Confirm the intended isolated staging product environment and the signed-only preset **gullygroom_staging_signed**. Disable unused unsigned presets and unrelated automatic uploads. Verify authenticated delivery, explicit public IDs, no prefix/folder rewriting, no overwrite, no incoming or eager transformations, no forced conversion, no callbacks and no automatic publication of originals. Allow only JPEG on this server upload path. Keep lower account limits if available.
* In Security enable Strict Transformations. Avoid broad allowed transformation lists and referral exceptions. Verify signed f_auto and q_auto:good URLs and the private JPEG path. Do not rewrite or reorder signed transformations. Test unsigned denial with a new ID. Prior cached derivatives may require invalidation.
* Inventory previous browser-issued grants. If any ever existed, stop old issuance, allow the last signature window to lapse or rotate exposed credentials, and reconcile prior objects before enabling this path. Changing signing secrets also changes delivery signatures. Check usage alerts and restrict credential access. No dashboard setting above was applied here.
* Keep MEDIA_INGESTION_ENABLED=false (default) for the application pending approval. The standalone acceptance **test method** uses the real adapter directly without a Spring application or database. The test gate is independent of the application switch. Do not enable HTTP debug or Maven debug, trace request bodies, print environment variables or pass credentials on a command line.

## Live test command after separate approval only

Use an approved secret injector for MEDIA_CLOUD, MEDIA_API_KEY, MEDIA_API_SECRET and MEDIA_SIGNED_PRESET. In a fresh shell verify the staging cloud name independently and provide GG_APPROVED_STAGING_CLOUD as the literal string approved: followed by that name. Never derive this confirmation automatically from MEDIA_CLOUD. Keep the build cache prepared offline. From the repository root on Windows run only after approval.

~~~powershell
Set-Location gullygroom_backend
.\mvnw.cmd -o -ntp "-Dtest=CloudinaryStagingAcceptance" "-Dgg.accept.cloudinary=true" test
if ($LASTEXITCODE) { throw 'Cloudinary acceptance incomplete' }
~~~

The test is excluded from normal Surefire discovery. It requires both gates and the exact preset. It uses a synthetic 16×12 image with invented GPS data and a sanitized derivative. The path permits up to two distinct gg_accept_ UUID assets, four upload attempts including expiry and replay, six delivery requests and two destroy calls. No Admin API requests, real photos, external fetch targets or payments. No automated retry loop. Inspect provider usage and the test prefix after any interruption. The finally block attempts invalidating deletion and reports only synthetic IDs for failed cleanup. Deletion acknowledgement alone does not prove CDN purge.

Require expired timestamp denial, immutable replay with existing object and matching version/bytes, denied unsigned original and transformation, successful signed JPEG delivery with no EXIF/GPS indicators, no public avatar URL, valid private JPEG and acknowledged deletion. Treat any failure as a release blocker. Also verify dashboard strict mode independently, inspect alternate negotiated WebP/AVIF variants and purge propagation before wider use. A 404 alone cannot distinguish an inaccessible asset from a nonexistent one. Cross-user avatar authorization is exercised in local application tests.

## Release boundary

Use only the reviewed 8b22b5b application tree for a future combined rebuild, replacing old 4e2fbc1 references, tag and hash in the earlier release procedure. Rebuild frontend with VITE_DATA_MODE=http, VITE_BASE_PATH=/ and VITE_API_BASE_URL=/api/v1. Stage backend and frontend together with uploads off. Require explicit release approval, provider acceptance, CDN checks and container memory review before enabling MEDIA_INGESTION_ENABLED=true. Use MEDIA_MAX_BYTES=5000000, MEDIA_MAX_EDGE=6000 and MEDIA_MAX_PIXELS=20000000. Keep existing booking settings unchanged. For rollback disable media first and keep credentials away from any old browser-grant implementation. Preserve V16 and all existing appointments.

## Local evidence and reproduction

* CloudinaryMedia.java lines 35–69, 85–125 control opt-in, signing, outbound upload and delivery. MediaLibrary.java lines 94–160 and 201 enforce grants, single claim, revalidation and private reads. PhotoIngestion.java manages the child process. PhotoDecoder.java verifies still containers and creates fresh bytes. The frontend no longer receives or submits Cloudinary fields.
* Synthetic fixtures were generated locally with Pillow. gps.jpg has EXIF GPS latitude 1°2′3″ N, longitude 4°5′6″ E and a synthetic marker. The local test verifies decoded size, no EXIF block or marker, animation refusal and the exact SHA-256 fixture. A real JPEG, static PNG and static WebP sanitized successfully. Synthetic URL text, SVG, binary, video-like header, oversized body, animations and truncated input were rejected. No external URL was fetched.
* Local Docker image gullygroom-backend:phase515-8b22b5b, ID sha256:4a97a1429f96b1ea6558777bf0d3797e109e79b399e5b88254ad8cc85e310bde, built for Linux amd64 from the local Maven package with JAR digest 34a518e61b2371add1aa3e9cb0e98780b2887469a8238c116a22b8e5cc3ccf3b. A network-disabled decoder container with 512 MiB and one CPU accepted a synthetic 5000×4000 PNG in 2.69 s including Docker startup, refused 5000×4001 and 6001×2, and returned no bytes for animated PNG/WebP. This does not measure peak concurrent memory in AppSail.
* Isolated prod with dummy enabled provider settings, no outbound access, PostgreSQL 18.7, Redis 7.4.12, 1024 MiB, two CPUs and diagnostics applied 16 migrations and started in 25.25 s. Readiness returned 200. Unauthenticated binary requests at 1,200,000 and 5,000,000 bytes reached security (403). At 5,000,001 bytes nginx returned 413. Graceful shutdown and pool closure completed with exit 143, no OOM. Test containers were removed.
* The browser journey used the application binary endpoint with a real decoder and mocked storage. It covered mobile salon cover and gallery ordering, staff profile and portfolio, private customer avatar, fresh registration to mocked payment and confirmation, all three inboxes and appointment protections. The populated prod image check verified role denial, readiness, next slot 09:45 IST and quote in a UTC browser with an Asia/Kolkata JVM.

Local regression commands, with the production frontend built first, Docker running, Edge installed and playwright-core available through NODE_PATH, follow. Keep real credentials out of this regression shell.

~~~powershell
$root=(Get-Location).Path
Set-Location "$root/gullygroom_frontend"
$env:VITE_DATA_MODE='http'
$env:VITE_BASE_PATH='/'
$env:VITE_API_BASE_URL='/api/v1'
npm.cmd run build
npm.cmd run lint
npm.cmd run test -- --maxWorkers=2
Set-Location "$root/gullygroom_backend"
$env:GG_BROWSER='true'
$env:GG_BROWSER_ZONE='UTC'
$env:JAVA_TOOL_OPTIONS='-Duser.timezone=Asia/Kolkata'
$env:GG_ACCEPT_IMAGE=docker image inspect gullygroom-backend:phase515-8b22b5b --format '{{.Id}}'
if (!$env:GG_ACCEPT_IMAGE) { throw 'Missing reviewed image' }
.\mvnw.cmd -o -ntp verify
~~~

Final local result — Maven verify passed 104 tests with no failures, errors or skips in 3 min 33 s. No Netty rejectedExecution recurrence. Vitest passed 92 tests in nine files. ESLint and the same-origin frontend build passed. The 196 tests exclude the manual live gate.
