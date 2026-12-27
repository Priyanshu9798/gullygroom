# Phase 09E.2 infrastructure resource budget

All figures here are **analytical scenarios**, not measured process demand or approved production settings. Source and local constraints: [assessment](phase-09e2-jvm-infrastructure-performance.md). Public plan pages retrieved 28 December 2026; account entitlements remain unverified.

## JVM/container scenarios

The Zoho launcher fixes the JVM sizing input at 1,024 MiB and asks for 70% heap, or approximately 717 MiB, independent of actual container allocation. The generic Dockerfile asks for 75% of container-visible RAM. Heap is only part of RSS. Metaspace, compressed class space, code cache, thread stacks and carrier threads, direct buffers, JIT/GC structures, native libraries, nginx and headroom all consume memory. None was measured for the application.

| Container scenario | Zoho nominal heap target | Generic 75% target | Assessment |
| --- | ---: | ---: | --- |
| 256 MiB | ~717 MiB | 192 MiB | Zoho target exceeds allocation; unsuitable on source arithmetic alone. Generic target leaves 64 MiB for native/process overhead, unproven. |
| 512 MiB | ~717 MiB | 384 MiB | Zoho target exceeds allocation; unsuitable if effective. Generic leaves 128 MiB, unproven. |
| 768 MiB | ~717 MiB | 576 MiB | Zoho leaves ~51 MiB before native/nginx; unsafe as a planning assumption. Generic leaves 192 MiB, unproven. |
| 1,024 MiB | ~717 MiB | 768 MiB | Nominal 307/256 MiB nonheap allowance; measure peak total RSS and headroom. |
| 2,048 MiB | ~717 MiB | 1,536 MiB | Hosted entitlement and actual peak unknown; larger instance is not approved. |

These are heap *ceilings/targets derived from launch flags*, not observed committed heap. The 1 GiB MaxRAM flag may interact with container detection; verify `jcmd VM.flags` and `GC.heap_info` inside the exact image before relying on the target. No Xms, Xmx or ActiveProcessorCount override is proposed. Default GC was not observed for the application; a host `java -version` is insufficient.

## PostgreSQL connection envelope

Production Hikari maximum is 15 and minimum idle 2 per backend instance, with a 5 s acquisition timeout. Potential pool maxima are 15, 30 and 45 for one, two and three instances. Add at least migration/administrative/recovery connections separately; these are not included in those totals. If a future booking service has its own pool, the envelope becomes `15 × current backend instances + booking pool maxima + other connections`; no booking pool size is approved. Illustrative alternative caps of 2, 4, 6, 8 or 10 would yield 2–30 across one to three instances, **but cannot be selected without observed acquisition waits, booking contention, throughput and provider connection limits**. Actual active connections and direct/pooled Neon mode are unknown. Transaction pooling may have JDBC, prepared-statement, session-state or Flyway implications requiring compatibility proof.

## Redis and scheduled work

Security/SMS Redis has no public application cache. Published [Upstash Free pricing](https://upstash.com/pricing/redis) lists 500,000 monthly commands, 250 MB and 10 GB transfer; actual entitlement and billing of Lua calls are unknown. At 30 days, 500,000 commands is about 16,667/day as a simple quota ratio, **not a safe traffic target** because security and SMS commands, retries, health checks and provider billing all matter. Preserve fail-closed behavior and counter TTLs.

Ten fixed-delay schedules have a theoretical per-instance maximum of 19.2 invocations/minute, 1,152/hour and 27,648/day with continuous uptime and negligible execution time. This consists of five 60 s, two 30 s, one 10 s, one 15 s and one 300 s job. For three continuously active instances that arithmetic becomes 82,944 invocations/day; scale-down, start delays and disabled paths reduce real executions. No SQL-per-invocation or active processing rate is inferred. Document purge at 10 s and reconciliation at 15 s merit idle instrumentation before any change; booking expiry and financial behavior have priority over speculative savings.

## Published provider boundary

[Catalyst AppSail limits](https://docs.catalyst.zoho.com/en/faq/serverless/appsail-resource-limits/) publish 128–2,048 MB instance choices, default 512 MB, 100 concurrent requests/instance, up to five instances, 30 s request deadline and 10 s listen deadline. That request concurrency is a provider ceiling, not proven safe backend concurrency. [Neon Free pricing](https://neon.com/pricing) publishes 100 CU-hours/month/project, 1 GB storage and 5 GB egress. No provider-specific active connection allowance, CPU entitlement, autosuspend latency or current account setting was verified. Do not turn any public limit into an application SLO.

## Decision gate

The host had only ~0.63–0.75 GB available and Docker was inaccessible, so no reliable app/container RSS, GC, Hikari, PostgreSQL or Redis baseline exists. Retain settings until a same-image, same-fixture local run measures peak process/container memory, GC after warmup, pool pending/acquisition, direct/pooled connection behavior, Redis commands and bounded request/worker contention. Any production JVM, pool, worker schedule, infrastructure or booking-service change requires separate approval and focused correctness verification.
