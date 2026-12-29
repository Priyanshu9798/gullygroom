# BE.1 backend runtime verification — 28 December 2026

**Result: BLOCKED before application launch.** This is a fresh local preflight, not a backend startup, Flyway, Redis, health, or HTTP acceptance result. No hosted service was contacted, no provider message sent, and no application test was executed in this audit.

| Check | Observed evidence | Result |
| --- | --- | --- |
| Git | `feature/phase-10-frontend-design-system` at `cd20e3183fbcb1084a9ff5ec2a938c2f76258eb7`; only five previously excluded untracked paths | PASS baseline |
| Java and build tools | Temurin Java 21.0.13.1; `mvn.cmd`, `mvnw.cmd`, and local Maven repository present | AVAILABLE; compile not run |
| Host memory | Windows `GlobalMemoryStatusEx`: 5.86 GiB total, 0.55 GiB available, 90% load | BLOCKED for JVM + database + Redis |
| Docker | Docker Desktop CLI installed; Desktop/backend process absent; `docker info` cannot find `//./pipe/docker_engine` | ENGINE UNAVAILABLE |
| Local ports | TCP probe: 5432 closed; 6379 closed; 8080 open and owned by unrelated `httpd` PID 5116 | DATABASE/REDIS UNAVAILABLE; 8080 CONFLICT |
| Environment | No backend `.env`; no relevant DB/Redis/provider variables in this process (one unrelated `POSTGIS_ENABLE_OUTDB_RASTERS` variable) | No verified isolated runtime configuration |
| Disk | The sandbox did not return a reliable free-space value from `Get-PSDrive`/`Get-Volume` | UNVERIFIED |
| Profiles | `application.yml` defaults to `dev`; dev defaults point at localhost PostgreSQL/Redis; `test` also expects Redis localhost; prod requires explicit credentials/keys | Source verified; no profile activated |
| Outbound integrations | Dev provider defaults are `none`; booking emails and test refund dispatch default off; prod requires explicit secrets | Configuration source only |

**Commands executed:** `java -version`; `Get-Command` for Maven, Docker, PostgreSQL and Redis tools; `docker info --format '{{.ServerVersion}}'`; `docker ps`; `Get-Process`/`Get-Service`; Python `socket.connect` to 127.0.0.1 ports 5432, 6379 and 8080; Windows `GlobalMemoryStatusEx`; Git status/branch/HEAD; source reads. Docker commands failed before reaching a daemon. A CIM memory query was access denied; the alternate Windows API returned the values above. No `mvn compile`, tests, `spring-boot:run`, HTTP request, container start, or database migration was attempted because the machine lacked memory and isolated local dependencies. Earlier Phase 08/09 build and disposable database reports are historical evidence, not this run's result.

**Startup checklist for a later safe run:** obtain at least a workable memory margin and a running Docker engine; identify a disposable database and Redis instance and nonconflicting application port; verify every resolved DB/Redis host is loopback or the approved isolated environment without printing credentials; use dev/test non-sending providers and disable outbound financial jobs; compile sequentially; start only database and Redis; run the backend; capture timestamps for Spring context, Flyway, Hikari, Redis, scheduled jobs and port binding; call `/actuator/health`, `/actuator/health/liveness`, `/actuator/health/readiness`, and `/api/v1/status`; run synthetic role HTTP journeys; shut down gracefully. Do not substitute hosted provider URLs or a local pre-existing database of unknown ownership. Never interpret `UP` as complete business acceptance.

**Current runtime evidence:** Spring context NOT TESTED; JDBC connection NOT TESTED; Flyway 51 migrations NOT TESTED in this session; Hikari initialization NOT TESTED; Redis connection NOT TESTED; security configuration startup NOT TESTED; scheduled jobs initialization NOT TESTED; health/readiness NOT TESTED; graceful shutdown NOT TESTED. Actual startup duration and health response are unavailable.

## BE.1A/BE.1B second preflight — 28 December 2026

The user reports Docker Desktop **working from their PowerShell**: Server 29.9.3, WSL2 backend, 12 logical CPUs, 2.767 GiB Docker memory, zero running containers and three existing images. This is user-observed evidence, distinct from Codex access. The Codex process still cannot access Docker: `docker info` and `docker ps` returned `permission denied while trying to connect to the docker API at npipe:////./pipe/docker_engine`, with a Docker configuration-file access warning. The engine's reported version and memory were therefore **not independently verified from Codex**. A fresh `GlobalMemoryStatusEx` call found 5.86 GiB physical RAM, **0.64 GiB available (89% load)**. `Get-NetTCPConnection` found no listener on 8081 and a loopback bind to `127.0.0.1:8081` succeeded. Port 8080 remains owned by unrelated httpd PID 5116; it was not touched.

**Stop decision:** Docker pipe permission and host memory pressure both block a safe local workload. No repeated daemon attempt, container start, Maven run, application launch, provider call, migration or HTTP check followed. The proposed temporary override is `SERVER_PORT=8081` when a later isolated run is safe. See [second-laptop handoff](backend-completion-second-laptop-handoff.md) for an executable gated sequence. Earlier startup and test statuses remain unchanged; do not infer a running backend from Docker working in the user's separate shell.

## Low-memory Part 1 follow-up — 28 December 2026

The user confirmed unnecessary frontend servers/applications were stopped. A fresh host reading then fell to **0.35 GiB available, 93% memory load**. Docker access from Codex remained permission denied. Part 1 therefore stopped before Maven compilation or unit tests; Parts 2–5 were not started. See the [Part 1 result](backend-completion-part1-low-memory-verification.md). This is a resource/permission blocker, not a compile or test failure. The 62 outstanding entries and 33 production blockers are unchanged.
