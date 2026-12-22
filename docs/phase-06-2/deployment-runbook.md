# Final delivery verification | HOLD

The hosted build remains unidentified. These identifiers belong exclusively to the local test image.

|Identifier|Value|
|---|---|
|Backend Git source|11c19b3b2c9ce761c4be3489f518e20756c377ed|
|Final frontend gg-revision|848570ebea0ac4cab4561fd1649bdd58f6b2b888|
|Final frontend dist/index.html SHA256|7b95a57a336cce3a6d86e01e5b1b300175ddd3faf282cf1068b6bbe3170ab74c|
|Local image|gullygroom-backend:local-delivery-11c19b3b2c9ce761c4be3489f518e20756c377ed|
|Docker image ID and local OCI index|sha256:313309aa36c4ec1344aaec3502315f7c3a83d485ad838421dedb0ac47091a95b|
|linux/amd64 image manifest|sha256:e9057ecef47bb7dc60f7fdbd4a9b2ea8b40f875e521640980ce62d5ab162ec22|
|Image config|sha256:ba1bae047ba05782045af255cb324271d599d2d379741a914320e50ba92bf4f2|
|Maven JAR|291b521b965a0e166a4a45a91a37f147aa5c7ff5339c2b14e384d6957f42a5c0|
|Registry publication|None|

The verified label and startup identifier must agree with the revision supplied at build time. These are declared build inputs. They do not authenticate a checkout on their own. For a controlled build require a clean tree, capture git rev-parse HEAD and pin both image and frontend hashes. An omitted revision produces unknown rather than guessing. Only a full lowercase 40-character SHA may be supplied. No new public backend endpoint. Frontend metadata contains only gg-revision.

Local commands from a clean tested checkout root, one process at a time

~~~powershell
if (git status --porcelain) { throw "Expected clean checkout" }
$env:GG_BUILD_REVISION=git rev-parse HEAD
$env:MAVEN_OPTS='-Xmx192m -XX:ActiveProcessorCount=2 -XX:+UseSerialGC'
$env:MEDIA_INGESTION_ENABLED='false'
Set-Location gullygroom_backend
.\mvnw.cmd -o -ntp '-DargLine=-Xmx384m -XX:ActiveProcessorCount=2 -XX:+UseSerialGC' '-Drc.pg18=true' verify
if ($LASTEXITCODE) { throw "Verify failed" }
$sha=(Get-FileHash target/*.jar).Hash.ToLower()
$image="gullygroom-backend:local-delivery-$env:GG_BUILD_REVISION"
docker build --pull=false --platform linux/amd64 --build-arg "GG_BUILD_REVISION=$env:GG_BUILD_REVISION" --build-arg "APP_SHA256=$sha" -t $image -f Dockerfile.zoho .
if ($LASTEXITCODE) { throw "Image build failed" }
docker image inspect $image --format '{{.Id}} {{.Os}}/{{.Architecture}} {{.Config.User}}'
docker run --rm --network none --entrypoint sha256sum $image /app/app.jar
Set-Location ../gullygroom_frontend
$env:VITE_DATA_MODE='http'
$env:VITE_API_BASE_URL='/api/v1'
npm run build
if ($LASTEXITCODE -or !(Select-String -SimpleMatch $env:GG_BUILD_REVISION dist/index.html -Quiet)) { throw "Frontend identity unavailable" }
~~~

## Hosted V27 boundary

No migration changed during this correction. The earlier local document release already includes V28. Starting the new backend with the hosted database would trigger a forward migration. No such operation is authorized. Do not treat a deployment for delivery alone as schema-neutral. Establish the current hosted digest, V27 rollback binary, independent backup and tested recovery point before approval. Keep new ingestion, automatic cleanup and document storage off pending separate acceptance. Preserve provider locations, 2048 MB allocation, authentication and payment security. If the rollout fails before V28 commits, recover with the verified V27 pair. After V28 commits, prefer forward recovery or a separately tested V28-compatible binary. Do not assume the previous binary validates future Flyway history. Never edit checksums, delete V28 or silently restore over intervening writes. See rollback-runbook.md for coordination and reconciliation.

## Earlier local images

# HOLD | local verification image only

Runtime source 1e7416c6838f7840801ab13f31942ab311e6a7b8 on fix/phase-06-2-stabilization. No hosted identity inferred. Test-only and evidence commits follow. No registry digest or pushed tag. Do not run the earlier deployment examples.

- Image gullygroom-backend:local-media-1e7416c6838f7840801ab13f31942ab311e6a7b8
- ID sha256:5917088c1245a1e87346d4584452a379e086b6d72a3da19d68e1441673bf4c5a, linux/amd64, user gullygroom
- JAR be526bb0b9b9411fbb68302c88d3fba9bf69433e9a1771319550b0082b076d76 matched the Maven output and /app/app.jar
- Same-origin frontend dist/index.html SHA256 7098cb7d94b9122e9ec77d09480c7d4866d8c6d8b4b8dc19778565c36d21e035
- Production-profile isolated smoke took 14805 ms through login, protected denial, offers, existing confirmation, slot and quote. Single sample 319.6 MiB of 1 GiB, CPU 2.16%. Shutdown 143, OOM false, supervisor complete, no forced kill. No hosted sizing inference.

Local reproduction from repository root at the tested source after successful Maven verify

~~~powershell
$rev=git rev-parse HEAD
$sha=(Get-FileHash gullygroom_backend/target/*.jar).Hash.ToLower()
docker build --pull=false --platform linux/amd64 --label "org.opencontainers.image.revision=$rev" --build-arg "APP_SHA256=$sha" -t "gullygroom-backend:local-media-$rev" -f gullygroom_backend/Dockerfile.zoho gullygroom_backend
~~~

No promotion. Review the new switches and V28 recovery requirements first. Maintain AppSail 2048 MB, existing database and Redis. Disable new photo ingestion at any approved cutover until isolated security acceptance. Keep document storage disabled. Do not run remote cleanup until separately authorized.

## Historical deployment examples

# Deployment hold

Release source 48a712ab1eadac75568ec0b708c0d7d3f269fd6f. Docker build inputs unchanged since ec0cf47, subsequent edits confined to tests and documentation. Local linux/amd64 image runs as gullygroom, size 592872310 bytes. Image ID sha256:bce52bef093912daa8a5aa26742a8d22ecf720cb1dd79ed7d40eea1873bbbb84. JAR SHA256 85020ea8e6115069edd615c96f8ca6fad07aa8de96745057f19aafd29eea5f7b. Registry digest unavailable. Old zoho-v10 tag unchanged.

No rollout until explicit approval. Confirm live provider cleanup and delivery acceptance, approve disabling ingestion, confirm document scope, resolve or operationally account for intermittent 503, capture current V27-compatible artifacts and existing site revision. Capture protected config and compare keys without printing values. Verify database recovery and single-worker-generation procedure. Keep 2048 MB RAM, port 9000 and all unrelated flags. Dockerfile.zoho verifies the supplied JAR, copies metrics.awk and supervisor. Nginx enforces 5,000,000 bytes on finish and uses 2s connect, 25s read/send upstream.

After approval only, from the release workspace with a separate secure output path. Avoid the obsolete gg-v10-release catalyst.json pointing to v10. Use an approved linked Catalyst configuration targeting this archive and the current frontend source. Confirm exact project, no provisioning, production promotion or secret files in uploads.

~~~powershell
$rev='48a712ab1eadac75568ec0b708c0d7d3f269fd6f'
$image="gullygroom-backend:phase062-$rev"
if ((docker image inspect $image --format '{{.Id}}') -ne 'sha256:bce52bef093912daa8a5aa26742a8d22ecf720cb1dd79ed7d40eea1873bbbb84') { throw 'Image changed' }
$tar=Join-Path $env:GG_RELEASE_DIR "phase062-$rev.tar"
docker image save --output $tar $image
if ($LASTEXITCODE) { throw 'Archive failed' }
Get-FileHash $tar
catalyst.cmd deploy appsail --project 75931000000070001 --name gullygroom-backend --source "docker-archive://$tar" --port 9000
~~~

Require stable readiness and liveness, unchanged Flyway history through V27, no concurrent old workers, no restart surge, correct allocation, protected 401 and public directory 200. Then with verified Slate linkage, HTTP mode, /api/v1 and base /:

~~~powershell
catalyst.cmd deploy slate gullygroom-frontend --project 75931000000070001 -m "Phase 06.2 $rev"
~~~

Verify same-origin session and CSRF, assets, directory and role permissions. Use only approved synthetic workflows. Record UTC time, backend and Slate revisions, 5xx and latency before reopening writes. Monitor worker duplicates, Redis errors, heap and DB pool through the approved observation window. No hosted action performed.
