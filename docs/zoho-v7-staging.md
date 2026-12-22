# Phase 05.13 | GullyGroom AppSail staging release zoho-v7

**Local release candidate, no remote action taken.** Built from the gg-booking working tree on feature/phase-05-booking, HEAD 423e789 plus local changes. No standalone programs are in the release build. No push, remote configuration, hosted database access, deployment or Phase 06 work.

## Findings and fixes

The original hosted stall after Flyway remains unattributed. The supplied successful Java run establishes that AppSail can start that Java workload. It does not exercise Hibernate, Redis, Spring Data query compilation or the GullyGroom footprint. A pause in completed GC events does not identify which thread waited. Prior status 137 alone cannot establish OOM. Require same-instance timings, last repeated bean, thread CPU and stack, cgroup events and platform termination reason before attributing the hosted gap.

1. The prior Zoho Dockerfile inherited /app/app.jar from v5. A new image could still run the old application. Dockerfile.zoho now replaces that file with the Maven artifact and checks its required SHA-256 at build time. The build-specific ignore file permits only the JAR and runtime inputs. The runtime uses the same local v5 Alpine JRE, nginx and unprivileged gullygroom account. The lower image still contains the old JAR. Only the verified replacement is launched.
2. The old timeout removed the monitoring marker and left both processes alive indefinitely. start-zoho.sh now supports an independent, opt-in initial bind deadline. Set GG_BIND_TIMEOUT_SECONDS=180 **only on the confirmed already migrated staging service**. Until the first localhost:8080 bind the supervisor checks once a second. At expiry it records a snapshot if enabled, requests TERM, allows 30s for shutdown, then kills unresponsive children and returns 124. This bounds the stale nginx-only condition when the supervisor can run. It cannot guarantee a platform restart or progress during a complete instance freeze. Once bound, later readiness failures never trigger this deadline. For initial or lengthy migrations leave the deadline at its default 0. Repeated 124s require intervention, not a restart loop.
3. With JVM container discovery deliberately disabled in a 1024 MiB test container, v6 selected a 1984 MiB heap ceiling. The AppSail script now bounds the memory sizing input to 1024 MiB with -XX:MaxRAM=1024m and retains MaxRAMPercentage=70 and TieredStopAtLevel=1. The same visibility-loss test selected 718 MiB on v7. No CPU override. Native allocations, nginx and filesystem cache still need headroom. Never set the test-only -XX:-UseContainerSupport on AppSail.
4. Redis failure previously returned readiness 200 while global health returned 503. Production readiness now includes readinessState, db and redis because critical authentication and rate limiting depend on Redis. Liveness stays independent. This is a real dependency check. Spring validation and Flyway are unchanged.
5. GullyGroomApplication now uses its normal executable JAR and main class for both modes. GG_TRACE_SPRING=true opts into bounded StartupTrace sampling every 5s for up to 36 samples. It reports synchronous Spring steps and restricted bean names without arguments, request data or environment contents. The existing opt-in agent and PID 1 report JVM progress, mount-aware cgroup metrics and /proc counters. A busy or suspended process can miss samples. The observer marks completion on disk independently of log transport.

**Lifecycle.** nginx binds the AppSail port early. Tomcat initialization precedes socket readiness. Hikari allows 5s to acquire a connection, which does not limit every JDBC operation. Flyway validates and migrates, Hibernate reads metadata and validates mappings, and Spring eagerly creates repositories and parses queries. Local startup samples included entityManagerFactory and shopRepository. The new trace does not infer a deadlock from one frame. Redis connect and operation timeouts are 2s. The production configuration validator checks credentials, CORS, secure cookies and OTP safety. Demo runners are excluded. Keep admin bootstrap off. Razorpay and Brevo calls are on request or worker paths. Booking constructors wire dependencies. Scheduled expiry, notifications and refunds can run after context refresh. No payment, email, security, scheduling, pool sizing, migration or booking logic was altered.

## Results

[Selected UTC evidence](zoho-v7-evidence.txt). Docker Desktop linux/amd64 with isolated PostgreSQL 18.7 and password-protected Redis 7.4.12, synthetic secrets, no published ports and no external egress. 1024 MiB RAM with no extra swap. The 1G writable layer option was requested. Actual AppSail disk and CPU enforcement remain unverified. Time is JVM uptime at Spring Started. Peak covers container memory through the first successful readiness request.

| Scenario | JVM seconds | Peak MiB | Outcome |
|---|---:|---:|---|
| Existing V15, 2 CPU | 11.962 | 316.0 | Ready, all 15 migrations validated |
| Fresh V15, 2 CPU | 12.239 | 316.7 | Ready, all 15 migrations applied successfully |
| Existing V15, 0.25 CPU | 67.002 | 329.9 | Ready at 71s, throttled during 730 of 745 periods |

- Through nginx, health, readiness and public shops returned 200. Anonymous visits and disabled API docs returned 401. Refresh without CSRF returned 403. Same outcomes on fresh and existing databases.
- Redis removed during service: readiness 503, liveness 200. Restoring Redis returned readiness 200 twice without a restart. Hibernate rejected a disposable V15 clone with a deliberately renamed app_metadata.meta_value column, exiting 1.
- The stopped-JVM test used a shortened 25s deadline after launching against V15. Java was suspended after Flyway reported up-to-date. PID 1 timed out at 25s, exhausted its grace period and exited 124, OOMKilled=false. This tests recovery behavior, not the hosted cause.
- Maven offline verify with GG_BROWSER=true passed 94 tests, zero skipped/errors/failures. Frontend Vitest passed 82 in 8 files. Production frontend build passed. ESLint exited successfully with 10 existing warnings and zero errors. Browser coverage used mocked payment and email services.

## Tested artifact

- gullygroom-backend:zoho-v7, linux/amd64, local Docker ID sha256:571726a69858300dd59261d8c9fa6088c36c261671a32bc062950a1720487e7d
- Maven and runtime /app/app.jar SHA-256 ff74e2e8ed901f980e77f95733d36d41d62f4349029d8e781a1f59dba5ed8af9
- gullygroom_backend/target/release-check/gullygroom-zoho-v7.tar, 216359424 bytes. SHA-256 f06acbcffabf7ac70251735cd2ba4f8747da84e453af8d1f21c397d3b26aad95. The ignored target directory is cleared by Maven clean. The platform-specific archive was inspected for architecture, tag and JAR label.

## Local reproduction

Start in gg-booking. These are the workstation's offline commands using the existing Maven cache, Java 21, frontend dependencies, Edge and playwright-core. The alternative rebuild tag protects the tested image. Timestamps can change the digest, so verify any rebuild independently.

```powershell
Push-Location gullygroom_frontend
foreach ($task in 'test','lint','build') {
  npm.cmd run $task
  if ($LASTEXITCODE) { throw "Frontend $task failed" }
}
Pop-Location
Push-Location gullygroom_backend
$env:NODE_PATH = "$env:TEMP/gg-phase04-tools/node_modules"
$env:GG_BROWSER = 'true'
.\mvnw.cmd -o -ntp verify
if ($LASTEXITCODE) { throw 'Backend verification failed' }
if ((docker image inspect gullygroom-backend:zoho-v5 --format '{{.Id}}') -ne 'sha256:df85f912e1a6c767a26b2f1fcaef7efe6f005ed27ff1b74b26534ed75f2d3f87') { throw 'Unexpected runtime base' }
$sha = (Get-FileHash target/gullygroom-backend-0.1.0-SNAPSHOT.jar).Hash.ToLowerInvariant()
docker build --platform linux/amd64 --pull=false -f Dockerfile.zoho --build-arg "APP_SHA256=$sha" -t gullygroom-backend:zoho-v7-rebuild .
if ($LASTEXITCODE) { throw 'Build failed' }
Pop-Location
```

## Exact AppSail settings for the approved staging rollout

Use the existing GullyGroom backend service, custom container runtime, Linux amd64, 1024 MB memory, 1024 MB disk and external port 9000. Leave the command override empty. The image entrypoint is /bin/sh /app/start-zoho.sh. AppSail injects X_ZOHO_CATALYST_LISTEN_PORT, default 9000. The wrapper exports SERVER_ADDRESS=127.0.0.1 and SERVER_PORT=8080 for Spring. No direct port override. Do not use a standalone service. Keep nginx because [AppSail requires an early listener](https://docs.catalyst.zoho.com/en/serverless/help/appsail/appsail-basics/).

Set these service variables for this V15 staging rollout after approval. Preserve existing service secrets without printing or copying them into the build.

```dotenv
SPRING_PROFILES_ACTIVE=prod
GG_BIND_TIMEOUT_SECONDS=180
GG_STARTUP_DIAGNOSTICS=true
GG_TRACE_SPRING=true
SWAGGER_ENABLED=false
AUTH_COOKIE_SECURE=true
RATE_LIMIT_ENABLED=true
ADMIN_BOOTSTRAP_ENABLED=false
LOG_LEVEL_APP=INFO
```

- Keep the approved staging DB_URL (jdbc:postgresql://... with its existing TLS options), DB_USERNAME and DB_PASSWORD. Confirm the named database is staging and already V15. Do not point this image at production. Keep REDIS_HOST, REDIS_PORT, REDIS_PASSWORD and existing TLS configuration. For a TLS-only endpoint ensure SPRING_DATA_REDIS_SSL_ENABLED=true. Do not enable TLS against a plaintext port.
- Retain JWT_ISSUER, JWT_AUDIENCE, JWT_PRIVATE_KEY_PEM, JWT_PUBLIC_KEY_PEM and OTP_HMAC_SECRET (at least 32 bytes). CORS_ALLOWED_ORIGINS must be the exact approved frontend origins. Preserve the existing AUTH_COOKIE_SAME_SITE, TRUSTED_PROXY_IPS and CSRF settings.
- Preserve existing BOOKING_SITE_URL, BOOKING_EMAIL_ENABLED, EMAIL_PROVIDER, EMAIL_API_KEY, EMAIL_FROM_ADDRESS, EMAIL_SENDER_NAME, SMS settings, Razorpay test credentials RAZORPAY_KEY_ID, RAZORPAY_KEY_SECRET and RAZORPAY_WEBHOOK_SECRET, and BOOKING_TEST_REFUNDS. Do not activate live keys or add dispatch jobs. Existing workers may resume on startup. Review the staging queue before rollout.
- Remove obsolete GG_DIRECT_PORT if present. Check for stale command, SPRING_* health overrides, JAVA_TOOL_OPTIONS or JDK_JAVA_OPTIONS that would override the tested configuration. No extra JVM flags required. Changes to hosted variables can restart the service and need approval.

## Approval-only deployment and checks

No hosted actions were performed. Use the [Catalyst custom runtime archive deployment](https://docs.catalyst.zoho.com/en/serverless/help/appsail/custom-runtimes/deploy-from-cli/) with the tested local archive. This path needs no Docker Hub or Git push. Confirm the active Catalyst organization, project and staging environment. Do not accept service creation, production promotion or a different target. The exact service name and ID must come from the authorized staging account.

```powershell
# From gg-booking, only after staging deployment approval
$archive = (Resolve-Path 'gullygroom_backend/target/release-check/gullygroom-zoho-v7.tar').Path
if ((Get-FileHash $archive).Hash -ne 'F06ACBCFFABF7AC70251735CD2BA4F8747DA84E453AF8D1F21C397D3B26AAD95') { throw 'Archive mismatch' }
$project = Read-Host 'Approved staging Catalyst project ID'
$api = Read-Host 'Existing GullyGroom staging AppSail service name'
catalyst.cmd deploy appsail --project $project --name $api --source "docker-archive://$archive" --port 9000
if ($LASTEXITCODE) { throw 'Staging deployment failed' }
```

Follow one instance ID from its first request. Require nginx on the injected port, prod active, validation of all 15 migrations, schema current at V15, Hibernate startup, Tomcat started, Spring Started and watchdog=ready. An early nginx 503 can precede Tomcat. A permanent 503, any 500, unexpected migration or exit 124 fails acceptance.

```powershell
$base = (Read-Host 'Approved staging API origin including https').TrimEnd('/')
foreach ($i in 1..3) {
  foreach ($path in '/actuator/health','/actuator/health/readiness','/api/v1/shops','/api/v1/visits') {
    $response = Invoke-WebRequest -Uri "$base$path" -SkipHttpErrorCheck -TimeoutSec 25
    $expected = if ($path -eq '/api/v1/visits') { 401 } else { 200 }
    if ($response.StatusCode -ne $expected) { throw "$path HTTP $($response.StatusCode)" }
    if ($path.StartsWith('/actuator/') -and ($response.Content | ConvertFrom-Json).status -ne 'UP') { throw "Unhealthy $path" }
    "$path HTTP $expected"
  }
  Start-Sleep -Seconds 5
}
```

Use PowerShell 7 once startup has completed. Check known staging shops and absence of new error bursts without exposing customer data. Do not run transactions, payments or email tests. After capture, disable tracing and startup diagnostics through an approved configuration change. Keep the bind deadline independent. If the app fails, preserve both log streams and history before further changes. Check main stacks and bean transitions against CPU deltas and termination events. For a bound service with readiness 503 inspect database and Redis connectivity first. Do not blindly redeploy. Restore an explicitly approved V15-compatible archive and its prior environment if required. v5/v6 previously stalled and are not known-good fallback releases. Never revert migrations to roll back this image.
