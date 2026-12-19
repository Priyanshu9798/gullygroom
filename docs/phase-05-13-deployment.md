# Deployment preparation only

No deployment, push, registry upload, hosted migration or configuration change was performed. Use these PowerShell commands only after separate release and hosted database approval. Start in gg-booking with Docker Desktop, Java 21, Node, npm and the installed Catalyst CLI. Obtain the existing Catalyst project identifier and service names from the operator. Select the authorized environment before release. Do not create new services.

## Local packaging

The tracked Dockerfile uses a Java 21 Maven stage and an Alpine JRE, runs as gullygroom and places the jar at /app/app.jar. The existing untracked Dockerfile.zoho inherits gullygroom-backend:phase05-base, adds nginx and uses start-zoho.sh to run Java on loopback 8080. nginx listens on X_ZOHO_CATALYST_LISTEN_PORT with a 9000 fallback. The script normalizes line endings during image build. These three Zoho inputs and the local Slate linkage were preserved outside Git. A fresh clone needs the operator's reviewed copies. Docker and Zoho compatibility was reviewed statically. This phase did not build the Zoho image.

~~~powershell
$ErrorActionPreference = 'Stop'
$root = (Get-Location).Path
$revision = git rev-parse --short HEAD
$archive = Join-Path $env:TEMP "gullygroom-$revision.tar"
Set-Location "$root/gullygroom_backend"
foreach ($inputFile in 'Dockerfile.zoho','nginx-zoho.conf','start-zoho.sh') {
  if (!(Test-Path -LiteralPath $inputFile)) { throw "Missing approved file $inputFile" }
}
docker build --platform linux/amd64 -f Dockerfile -t gullygroom-backend:phase05-base .
if ($LASTEXITCODE) { throw 'Base build failed' }
docker build --platform linux/amd64 -f Dockerfile.zoho -t "gullygroom-backend:$revision" .
if ($LASTEXITCODE) { throw 'Zoho build failed' }
docker save --output $archive "gullygroom-backend:$revision"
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

Before publishing, confirm the database is backed up and recovery tested. Review V14 backfill size and V15 write contention on a disposable representative copy first. Verify the intended API process can apply Flyway on startup. Keep APP_DEMO_BOOKING, APP_DEMO_SALON and BOOKING_TEST_REFUNDS disabled. Confirm HTTPS, the existing same-origin Worker, CSRF, refresh cookies, raw webhook forwarding, Redis, the Brevo sender and test-mode credentials. Never put secrets in Vite variables. Confirm the linked Slate project builds gullygroom_frontend with the three settings above and serves dist with SPA fallback. Local environment flags alone do not configure a hosted build.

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
# Verify API readiness and Flyway V15 in the approved environment before continuing.
Set-Location "$root/gullygroom_frontend"
catalyst.cmd deploy slate $web --project $project -m "Booking and inbox repair $revision"
if ($LASTEXITCODE) { throw 'Check Slate output' }
Set-Location $root
~~~

Keep Cloudflare routes unchanged. Confirm cache headers prevent sharing personalized API responses. Follow [hosted testing](phase-05-13-hosted-testing.md).

## Rollback

Pause checkout, email dispatch and refund workers under operator control. Retain original provider IDs and pending events. Roll back Slate first to the prior compatible artifact. Before reverting AppSail, check the old sender against V10 and avoid running both delivery paths. Leave V14 and V15 intact. Rehearse Flyway compatibility for older binaries before switching. Recover forward when necessary. Never replay charges or delete event history as a rollback shortcut.
