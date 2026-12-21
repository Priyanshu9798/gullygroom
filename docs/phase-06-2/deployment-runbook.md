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
