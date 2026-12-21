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
