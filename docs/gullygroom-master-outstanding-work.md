# GullyGroom master outstanding-work register

**Reviewed 28 December 2026.** This register consolidates incomplete acceptance and optional decisions across Phase 07–09 reports and findings. The [CSV](gullygroom-master-outstanding-work.csv) is the field-complete canonical register; IDs and statuses below are generated from the same entries. A phase commit is not closure evidence. Recheck source evidence before closing any entry.

## Status rules

OPEN = not started; PARTIAL = some evidence or implementation; BLOCKED = documented dependency prevents work; DEFERRED = intentionally postponed; CONDITIONAL = only if new evidence justifies it; UNVERIFIED = implementation or configuration exists without acceptance; CLOSED = acceptance recorded; NOT APPLICABLE = documented exclusion. Closure evidence must be added to the CSV before changing an item to CLOSED. No item here is closed by inference.

## Current count

| Status | Entries |
| --- | ---: |
| BLOCKED | 18 |
| CONDITIONAL | 7 |
| DEFERRED | 4 |
| OPEN | 3 |
| PARTIAL | 10 |
| UNVERIFIED | 5 |
| **Total** | **47** |

**Production-blocking entries:** 22. A production-blocking flag records a gate that must be addressed for release; conditional architecture choices are not blockers.

## Outstanding items by category

| Category | IDs and current status |
| --- | --- |
| Authentication and session security | GG-OUT-001 UNVERIFIED |
| Tenant isolation and authorization | GG-OUT-002 PARTIAL |
| DTO mass-assignment testing | GG-OUT-003 PARTIAL |
| Administrator MFA and cleanup | GG-OUT-004 DEFERRED |
| Ingress WAF and DDoS | GG-OUT-005 UNVERIFIED |
| Dependency and container security | GG-OUT-006 PARTIAL |
| CI and supply-chain security | GG-OUT-007 PARTIAL |
| Booking concurrency and reliability | GG-OUT-008 PARTIAL |
| Payments refunds settlements | GG-OUT-009 PARTIAL |
| Hosted financial acceptance | GG-OUT-010 DEFERRED |
| Media and private-document security | GG-OUT-011 UNVERIFIED |
| Monitoring and business metrics | GG-OUT-012 PARTIAL |
| Redis telemetry and alerts | GG-OUT-013 PARTIAL |
| Alert delivery | GG-OUT-014 DEFERRED |
| Backup automation and retention | GG-OUT-015 PARTIAL |
| Disaster recovery | GG-OUT-016 PARTIAL |
| Financial and storage reconciliation | GG-OUT-017 DEFERRED |
| Browser performance | GG-OUT-018 BLOCKED; GG-OUT-019 BLOCKED |
| Frontend request and image performance | GG-OUT-020 BLOCKED |
| Frontend quality debt | GG-OUT-021 OPEN |
| JVM and native memory | GG-OUT-022 BLOCKED; GG-OUT-023 BLOCKED |
| Garbage collection and startup | GG-OUT-024 BLOCKED; GG-OUT-025 BLOCKED |
| Hikari and database budgets | GG-OUT-026 BLOCKED; GG-OUT-027 BLOCKED; GG-OUT-028 BLOCKED |
| Redis resource usage | GG-OUT-029 BLOCKED; GG-OUT-030 BLOCKED |
| Scheduled-job resource use | GG-OUT-031 BLOCKED; GG-OUT-032 BLOCKED |
| Backend concurrency | GG-OUT-033 BLOCKED; GG-OUT-034 BLOCKED |
| Docker runtime | GG-OUT-035 BLOCKED |
| Comparative backend performance | GG-OUT-036 BLOCKED |
| Hosted performance | GG-OUT-037 UNVERIFIED; GG-OUT-038 UNVERIFIED |
| Phase 10 frontend redesign | GG-OUT-039 OPEN |
| Phase 11 production acceptance | GG-OUT-040 OPEN |
| Deferred architecture | GG-OUT-041 CONDITIONAL; GG-OUT-042 CONDITIONAL; GG-OUT-043 CONDITIONAL; GG-OUT-044 CONDITIONAL; GG-OUT-045 CONDITIONAL; GG-OUT-046 CONDITIONAL; GG-OUT-047 CONDITIONAL |

## Highest-priority release gates

Hosted financial test-mode acceptance and administrator cleanup; ingress/WAF/DDoS; risk-based remaining authorization and DTO coverage; container/CI supply-chain checks; hosted private storage controls; business/Redis metrics and alert delivery; automated encrypted backups and a timed restore with mandatory session invalidation, signing-key rotation, privileged-access review and financial/storage reconciliation. See each P1 CSV entry for evidence and acceptance method. Existing local fixes remain accepted; the register does not reopen them.

## Blocked measurement dependencies

Browser items GG-OUT-018–020 require a working isolated browser; Chrome and Edge failed before a minimal page rendered, with GPU root cause unconfirmed. Actual JavaScript transfer, API and image request counts, responsive image selection, LCP, CLS and main-thread work remain unmeasured. Backend runtime items GG-OUT-022–036 require adequate memory and Docker access; available memory was about 0.63–0.75 GB, one swap sample about 1.88 GB, and Docker access was denied. No app or disposable services were started. GG-OUT-037–038 require authorized hosted inventory. Phase 09F can be planned, but no comparative backend acceptance follows without same-condition runtime samples.

## Deferred architecture decisions

GG-OUT-041–047 remain conditional. Option A retains React Query and optimized PostgreSQL; Redis remains for security and SMS spending. Public Redis caching, Caffeine, a new Redis instance, media variant pipeline, alternative storage, booking-service extraction and paid infrastructure need new evidence and separate approval. They are not automatically defects or release blockers.

## Recovery policy and future maintenance

The approved policy targets encrypted backups every six hours and 14-day retention, with proposed six-hour database RPO and four-hour RTO after prerequisites. Hosted automation and these targets are unverified. A rollback must invalidate sessions, rotate signing keys, review privileged access and reconcile financial and storage state before unsafe workers resume.

Every subsequent phase must read this register; identify affected IDs; update evidence, status and acceptance criteria; add newly discovered gaps; preserve stable IDs and blocked items; record closure evidence; keep conditional architecture separate; and report remaining production blockers. Do not delete an entry without documented resolution or explicit owner approval.

## Phase 09F.1 preparation update

The [benchmark plan](phase-09f1-benchmark-plan.md), [workload catalogue](phase-09f1-workload-catalogue.md), [result schema](phase-09f1-benchmark-result-schema.csv) and [unexecuted runbook](phase-09f1-execution-runbook.md) define future measurement for GG-OUT-022–036. Their CSV evidence and next actions now note preparation only. All 15 entries remain **BLOCKED** pending adequate host memory and Docker access; no runtime measurement or closure evidence was added. GG-OUT-018–020 browser blockers and GG-OUT-037–038 hosted gaps are unchanged. Totals remain 47 entries and 22 production blockers.
