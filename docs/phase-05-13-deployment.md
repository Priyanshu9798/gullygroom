# Phase 05 deployment guide

Use these commands only after separate release and hosted database approval. Start in gg-booking with Docker Desktop, Java 21, Node, npm and the installed Catalyst CLI. Obtain the existing Catalyst project identifier and service names from the operator. Select the authorized environment before release. Do not create new services.

## Local packaging

Build the Java application image and pass its explicit tag to the tracked Zoho wrapper. The wrapper installs Nginx, copies the tracked template and startup script, and inherits the freshly built JAR. Nginx listens on AppSail's configured port (9000 by default) and forwards to Java on loopback 8080. The Slate project linkage remains environment-specific.

~~~powershell
$ErrorActionPreference = 'Stop'
$root = (Get-Location).Path
$revision = git rev-parse HEAD
if ($LASTEXITCODE -or !$revision) { throw 'Source revision not available' }
if (git status --porcelain) { throw 'Use a clean checkout for a reproducible release' }
$base = "gullygroom-backend:base-$revision"
$image = "gullygroom-backend:zoho-$revision"
$archive = Join-Path $env:TEMP "gullygroom-$revision.tar"
Set-Location "$root/gullygroom_backend"
foreach ($inputFile in 'Dockerfile.zoho','nginx-zoho.conf','start-zoho.sh','StartupDiagnostics.java') {
  if (!(Test-Path -LiteralPath $inputFile)) { throw "Missing approved file $inputFile" }
}
docker build --platform linux/amd64 -f Dockerfile --label "org.opencontainers.image.revision=$revision" -t $base .
if ($LASTEXITCODE) { throw 'Base build failed' }
docker build --platform linux/amd64 -f Dockerfile.zoho --build-arg "APP_BASE=$base" -t $image .
if ($LASTEXITCODE) { throw 'Zoho build failed' }
docker image inspect $image --format '{{.Id}} {{index .Config.Labels "org.opencontainers.image.revision"}}'
if ($LASTEXITCODE) { throw 'Image identity check failed' }
docker save --output $archive $image
if ($LASTEXITCODE) { throw 'Archive failed' }
Set-Location "$root/gullygroom_frontend"
$env:VITE_DATA_MODE='http'
$env:VITE_API_BASE_URL='/api/v1'
$env:VITE_BASE_PATH='/'
npm.cmd ci
if ($LASTEXITCODE) { throw 'Install failed' }
npm.cmd run build
if ($LASTEXITCODE) { throw 'Frontend build failed' }
Set-Location $root
~~~

Before publishing, smoke-test the exact image on a disposable network with Postgres and Redis. Probe readiness through the Nginx port (9000), not merely an open port, and record the image ID and archive SHA-256. Confirm the database is backed up and recovery tested. Run the [V5 preflight](phase-04/preflight.sql) on a V4 copy if upgrading legacy staff data. Review V14 backfill size, V15 write contention and V16 refund retry columns on a disposable representative copy first. Verify the intended API process can apply Flyway on startup. Keep APP_DEMO_BOOKING, APP_DEMO_SALON and BOOKING_TEST_REFUNDS disabled. Confirm HTTPS, the existing same-origin Worker, CSRF, refresh cookies, raw webhook forwarding, Redis, the Brevo sender and test-mode credentials. Never put secrets in Vite variables. Confirm the linked Slate project builds gullygroom_frontend with the three settings above and serves dist with SPA fallback. Local environment flags alone do not configure a hosted build.

## Authorized deployment commands

These are prepared against the installed zcatalyst-cli deploy appsail and deploy slate command definitions. They require an authenticated CLI with the existing project and service linkage. Stop if the CLI selects a different target or proposes provisioning. No production promotion is included.

~~~powershell
$project = Read-Host 'Approved existing Catalyst project ID'
$api = Read-Host 'Existing AppSail service name'
$web = Read-Host 'Existing Slate service name'
if (!$project -or !$api -or !$web) { throw 'Missing target' }
Set-Location "$root/gullygroom_backend"
catalyst.cmd deploy appsail --project $project --name $api --source "docker-archive://$archive" --port 9000
if ($LASTEXITCODE) { throw 'Stop before Slate' }
# Verify API readiness and the expected Flyway version in the approved environment before continuing.
Set-Location "$root/gullygroom_frontend"
catalyst.cmd deploy slate $web --project $project -m "Booking and inbox repair $revision"
if ($LASTEXITCODE) { throw 'Check Slate output' }
Set-Location $root
~~~

Keep Cloudflare routes unchanged. Confirm cache headers prevent sharing personalized API responses. Follow [hosted testing](phase-05-13-hosted-testing.md).

## Rollback

Pause checkout, email dispatch and refund workers under operator control. Retain original provider IDs and pending events. Roll back Slate first to the prior compatible artifact. Before reverting AppSail, check the old sender against V10 and avoid running both delivery paths. Leave applied migrations intact, including V14–V16. Rehearse Flyway compatibility for older binaries before switching. Recover forward when necessary. Never replay charges or delete event history as a rollback shortcut.
