# Part 1 low-memory backend verification — 28 December 2026

**Decision: BLOCKED at preflight.** No compilation or application test ran. This is Part 1 only; Parts 2–5 were not started.

| Check | Actual result |
| --- | --- |
| Host RAM before user cleanup | 5.86 GiB physical; 0.64 GiB available; 89% load |
| Host RAM after user said unnecessary apps were stopped | 5.86 GiB physical; **0.35 GiB available; 93% load** |
| Host RAM at final documentation-only check | **0.56 GiB available; 90% load**; still insufficient for a safe Maven JVM |
| Docker from Codex | `docker info` and `docker ps` returned named-pipe permission denied; user separately reports working Docker Desktop Server 29.9.3 |
| Java | Temurin 21.0.13.1 installed |
| Maven | `gullygroom_backend/mvnw.cmd` exists; Maven 3.9.11 command installed; no Maven JVM invoked in this part |
| Maven test configuration | `pom.xml` has compiler and Boot plugins, JUnit/Mockito/Spring/Testcontainers dependencies; no explicit Surefire/Failsafe fork or parallel-test tuning was found. Do not assume default Maven execution is memory-safe. |
| Profiles | `application.yml` defaults to `dev`; dev expects local PostgreSQL and Redis. No Spring profile was activated. |
| Ports | Prior second preflight proved 127.0.0.1:8081 can bind. 8080 remains unrelated `httpd` PID 5116 and was not touched. |

**Exact commands/checks:** Python `GlobalMemoryStatusEx` before and after user cleanup; `docker info --format 'server={{.ServerVersion}} memory={{.MemTotal}}'`; `docker ps --format '{{.Names}} {{.Status}}'`; `java -version`; `Get-Command` for Maven wrapper, Maven and Docker; `git status --short`, branch and HEAD; read-only searches of `pom.xml`, application configuration and test source; no `mvnw` invocation. No process/container was started or stopped by this testing session, so peak test-process/container memory is **not applicable**. The observed host memory load was 93% after cleanup, not an application peak measurement.

**Source-classification result:** 41 `*Test.java` classes were discovered. Fourteen visibly declare Spring context/Testcontainers or Docker infrastructure; 27 are *candidate* unit classes without those markers, not proven dependency-free by execution. The smallest reviewed first batch is `BusinessHoursValidatorTest`, `PricingEngineTest`, `VisitPageLimitTest`, `VisitLimitsTest` and `DocumentPdfValidatorTest`; their source uses direct construction and/or mocks without a Spring test context or container. Complete test-source compilation still occurs before Maven runs a selected class and can consume substantial memory.

**Execution ledger:** compile NOT RUN; unique passing methods **0**; successful executions **0**; failed executions **0**; repeated executions **0**; backend startup/health/API **NOT TESTED**; new defect **none confirmed by execution**. Earlier source-only notification findings remain open. The complete pending class and API journey sequence is in [second-laptop handoff](backend-completion-second-laptop-handoff.md) and [test coverage ledger](backend-completion-test-coverage.csv). Do not retry a memory-intensive workload here without a fresh resource change and preflight.

**Register:** GG-OUT-055 and GG-OUT-062 remain BLOCKED. All **62** entries and **33** production blockers retain their classifications. No release gate closed. Part 2 must not start on this evidence.
