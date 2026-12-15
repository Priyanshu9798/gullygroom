# Phase 04 local verification

| Working directory | Command | Result |
|---|---|---|
| gullygroom_backend | `.\mvnw.cmd -o -ntp clean verify` | BUILD SUCCESS. 60 passed, 0 failed, 0 errors, 0 skipped |
| gullygroom_frontend | `npm.cmd ci --offline --include=optional --no-audit --no-fund` | 361 packages installed |
| gullygroom_frontend | `npm.cmd run lint` | 0 errors, 10 Fast Refresh warnings |
| gullygroom_frontend | `npm.cmd test` | 6 files, 76 passed, 0 failed |
| gullygroom_frontend | `npm.cmd run build` | Vite succeeded. Entry 407.40 kB, owner chunk 427.14 kB |
| gullygroom_backend | `docker compose config --quiet` | Passed |

The Maven run included existing local build edits. The separate Docker build used the tracked backend isolated from unrelated workspace edits. A Windows archive initially produced a CRLF wrapper and the shell reported `./mvnw: not found`. Restoring LF allowed the image build to pass. The repository now pins LF for mvnw and a new archive verified the line endings.

## Coverage

20 OperationsTest cases supplement 40 existing backend tests. PostgreSQL Testcontainers covered V3 upgrade with a legacy invitation, V4 validation, email verification and throttling, tenant permissions, invalid pricing, schedule overlap and adjacency, leave and archived images. Contention cases included simultaneous invitation acceptance, fourth-chair creation, stale updates and leave cancellation racing approval. Five new frontend tests cover schedule checks, zero versus absent pricing, duplicate submission, directory data and local time.

A small eligible-offers EXPLAIN ANALYZE took 10.815 ms with an index-only scan on staff_windows, primary key lookups and a small service table scan. No load test or throughput guarantee.

## Disposable integration checks

The local image gullygroom:phase04-final started against isolated PostgreSQL and Redis on the dev profile. Logs reported “Successfully applied 4 migrations to schema public, now at version v4” and “Started GullyGroomApplication in 39.898 seconds”. The sample public services request returned 200.

Playwright drove headless Edge against the Vite build and real API through a local proxy at 1366×900 and 390×844. Checks covered Classic Haircut and Rahul Sharma in the directory, offline staff, invitation expiry, readiness, preferred barber, maintenance, service creation, copying and saving schedules, assigned services and full-day leave. No horizontal overflow was measured. Email delivery was simulated.

Additional local API checks used disposable verified accounts. CSRF and login returned 200, salon creation 201, address and hours updates 200, submission 200 PENDING. Public services returned 404 before admin approval and 200 afterward. Customer, admin and unrelated owner staff requests each returned 403. Logout returned 204. These manual checks are separate from the 136 automated tests. The temporary containers and network were removed.
