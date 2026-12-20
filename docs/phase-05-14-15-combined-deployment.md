# Combined staging release, approval required

Runtime source 2885c29262c28e7f57224e45f96a3501a1cb1cab. Later test and documentation commits do not change runtime inputs. Follow [integration evidence](phase-05-15-14-integration-report.md). Do not deploy or publish without explicit release approval.

## Preconditions

* Record current AppSail archive digest, environment revision, Slate release and Worker configuration. Confirm the staging project and database identity independently. Take a restorable database snapshot, verify recovery in isolation and record the cutoff before restart. Review [historical hours](phase-05-14-hours-review.sql) read-only against an approved copy. Compare suspicious rows to owner records. Never bulk-shift clocks.
* Keep prod profile, Linux amd64, 1024 MB RAM and disk, port 9000, existing supervisor and nginx to 8080. Retain DB_URL, DB_USERNAME, DB_PASSWORD, REDIS_HOST, REDIS_PORT, REDIS_PASSWORD, JWT_ISSUER, JWT_AUDIENCE, JWT_PRIVATE_KEY_PEM, JWT_PUBLIC_KEY_PEM, OTP_HMAC_SECRET and CORS_ALLOWED_ORIGINS via existing secrets. Preserve TLS, CSRF, cookie and payment settings. Use only approved test-mode gateway and delivery sinks. Leave demo/bootstrap off. Keep existing GG_BIND_TIMEOUT_SECONDS and GG_STARTUP_DIAGNOSTICS policy.
* Follow [provider gates and CDN rules](phase-05-15-provider-setup.md). Set MEDIA_INGESTION_ENABLED=false and withhold all provider credentials. Block old service-image writes during cutover. V16 adds refund retry columns and index. V17 adds an empty media table and indexes through normal Flyway on startup. Validate V1–V15 checksums, privileges and migration history. No binary import, SQL repair or booking backfill.
* The trusted runtime is the existing local gullygroom-backend:zoho-v5 pinned in Dockerfile.zoho at sha256:df85f912e1a6c767a26b2f1fcaef7efe6f005ed27ff1b74b26534ed75f2d3f87. Provision that exact image from controlled storage on the builder. Do not pull an unrelated unqualified tag. Preserve digest resolution in the local image store. This is a dependency on prior layers, not a vulnerability or provenance certification. Scan inherited layers, including the old JAR, before publishing. Maven observer builder remains tag-based. Build reproducibility here means clean source suffices with the documented caches and images, without a bit-identical JAR guarantee.

## Local preparation in PowerShell

Use Java 21, Docker Desktop with Linux containers, Node/npm and a populated Maven cache or omit offline mode. Run from clean release root.

~~~powershell
$root=(Get-Location).Path
$runtime='2885c29262c28e7f57224e45f96a3501a1cb1cab'
git diff --quiet $runtime HEAD -- gullygroom_backend gullygroom_frontend ':(exclude)gullygroom_backend/src/test/**'
if ($LASTEXITCODE -or (git status --porcelain)) { throw 'Check release source' }
Set-Location "$root/gullygroom_frontend"
$env:VITE_DATA_MODE='http'
$env:VITE_API_BASE_URL='/api/v1'
$env:VITE_BASE_PATH='/'
npm.cmd ci
if ($LASTEXITCODE) { throw 'Install failed' }
npm.cmd run build
if ($LASTEXITCODE) { throw 'Build failed' }
Set-Location "$root/gullygroom_backend"
$tag='gullygroom-backend:phase515-integrated'
.\mvnw.cmd -o -ntp -DskipTests clean package
if ($LASTEXITCODE) { throw 'Package failed' }
$hash=(Get-FileHash target/gullygroom-backend-0.1.0-SNAPSHOT.jar).Hash.ToLowerInvariant()
docker build --no-cache --pull=false --platform linux/amd64 -f Dockerfile.zoho --build-arg "APP_SHA256=$hash" -t $tag .
if ($LASTEXITCODE) { throw 'Image failed' }
$archive="$env:TEMP/gg515-release.tar"
docker save -o $archive $tag
if ($LASTEXITCODE) { throw 'Archive failed' }
Get-FileHash $archive
Set-Location $root
~~~

Retest any rebuild against the [integrated regression suite](phase-05-15-14-integration-report.md) and record its new digest. The reviewed local archive is $env:TEMP/gg514int/phase515-integrated.tar. For this specific archive use the following values after approval.

~~~powershell
$root=(Get-Location).Path
$archive="$env:TEMP/gg514int/phase515-integrated.tar"
$expected='253870E5F8140346976202177BFF0933C62EEA1C2F37BE8773F58951BB9E5E32'
if ((Get-FileHash $archive).Hash -ne $expected) { throw 'Archive mismatch' }
~~~

## Migration preflight

Read history on an approved copy and verify against the release scripts. Preserve all successful checksums.

~~~sql
BEGIN READ ONLY;
SELECT version, script, checksum, success FROM flyway_schema_history ORDER BY installed_rank;
ROLLBACK;
~~~

Require V15 or earlier with matching history, or the exact reviewed V16 refund_queue_retry. A database with managed_media already at V16 must be excluded. Do not rename applied entries or run repair. Rehearse a separate lineage retaining that exact V16, adding refund retry as V17, or migrate verified data into a fresh canonical database with a separately approved cutover. Rehearse rollback with a schema-compatible binary before touching any persistent service.

## External operations only after approval

Start at repository root and use the reviewed archive above. No registry push is needed.

Deploy the reviewed archive under the existing authenticated CLI project. Ensure the project linkage and deployment metadata are available separately from Git.

~~~powershell
$project=Read-Host 'Approved staging project ID'
$api=Read-Host 'Existing AppSail service'
$web=Read-Host 'Existing Slate site'
if (!$expected) { throw 'Missing approved archive digest' }
if (!$project -or !$api -or !$web -or (Get-FileHash $archive).Hash -ne $expected) { throw 'Verify target and archive' }
Set-Location "$root/gullygroom_backend"
catalyst.cmd deploy appsail --project $project --name $api --source "docker-archive://$archive" --port 9000
if ($LASTEXITCODE) { throw 'Halt rollout' }
~~~

Follow one instance to Flyway V17, Tomcat, health and readiness 200, shops 200, anonymous visits 401 and CSRF denial 403. Stop on a timeout, replacement loop or persistent 503. Verify the linked Slate source revision and same-origin configuration before running the following. A Git-backed site requires separate approval to publish source. Do not deploy a stale linked revision.

~~~powershell
Set-Location "$root/gullygroom_frontend"
catalyst.cmd deploy slate $web --project $project -m "GullyGroom 05.14 + 05.15 2885c29"
if ($LASTEXITCODE) { throw 'Check Slate release' }
Set-Location $root
~~~

Verify SPA fallback, Worker routing, uncached authenticated responses and mobile loading. Repeat registration to confirmed booking with sandbox capture and three inboxes. Verify IST slots in UTC browser, incompatible edits, isolation, disabled upload behavior and legacy image reads. Defer private avatar, gallery, metadata and invalidation checks until separate media approval. Check media outages leave booking available. Measure real hosted performance separately.

## Recovery

Freeze uploads. Restore recorded Slate revision and application settings. Prefer a forward fix preserving V16 and V17, especially if the previous application does not validate against a higher Flyway version. Rehearse on a restored copy first. For an approved compatible rollback, set $archive and $expected to the verified previous archive and checksum and repeat only the AppSail block. Check readiness, old appointments and timezone behavior. Leave media keys and V16 intact. Do not supply credentials to the previous direct-upload version. Never drop V16 or V17, repair Flyway checksums or overwrite new bookings with a backup as an automatic rollback. Reconcile pending payments and media before resuming traffic.
