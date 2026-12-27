# Phase 08D local monitoring and observability

Scope: local source review and disposable PostgreSQL/Redis verification on `feature/phase-08-security-reliability` at base `e752b1a47cf6527815195c5d6ebc753f00c76231`. No hosted measurements, alert delivery, deployment, or Phase 09 cache implementation.

## Inventory and evidence

| Capability | Status | Evidence and limit |
| --- | --- | --- |
| HTTP timing/count/status | VERIFIED | Spring Boot Actuator/Micrometer `http.server.requests`; focused HTTP test checks meter registration. Use templated route labels only. No external exporter. |
| JVM and Hikari | VERIFIED | Actuator built-in meters; focused test checks `hikaricp.connections.active`. Pool configuration: maximum 15, minimum 2, acquisition timeout 5 seconds in production. Track active, idle, pending, timeout and acquisition time where registered. |
| Correlation and error log hygiene | VERIFIED | `CorrelationIdFilter` accepts only `[A-Za-z0-9._-]{1,64}` or generates a UUID. Header/MDC propagation and synthetic secret test; unhandled errors now log method, mapped route, correlation ID and exception class, without raw URI, message or throwable. Provider/security failure logs likewise use exception class only. |
| Health | VERIFIED locally | Only health, liveness and readiness are public. Local HTTP test checks public responses omit component details and unprivileged metrics/admin monitoring are denied. Production readiness includes DB and mandatory Redis; liveness is separate. Optional email/SMS/payment providers are not readiness dependencies. Hosted ingress remains unverified. |
| Admin monitoring | VERIFIED locally | Existing ADMIN endpoint `/api/v1/admin/monitoring` and dashboard. Added read-only REVIEW count and oldest age, using the existing `(status, updated)` index; local PostgreSQL test and controller test verify values. Existing page has no explicit polling. Existing combined pending count remains. Existing administrator JWT/MFA/allowlist controls are inherited; no dashboard change. |
| Refund, settlement and payment visibility | PARTIAL | Admin endpoint returns failed payments, payment reviews, failed settlements, pending refunds, REVIEW count and oldest age. No per-outcome counters, provider reconciliation status, duplicate webhook count or unmatched-provider metric. REVIEW monitoring never changes refund state or retries it. |
| Scheduled jobs | PARTIAL | Source confirms booking expiry, refund dispatch, notifications, media/document cleanup, offer expiry, retention and MFA cleanup. Existing DB claims and retry states protect work. No uniform last-success, duration, failure counter, pending-age or stalled-worker meter; do not infer job success from scheduler registration. |
| Redis | PARTIAL | Production readiness checks availability. No command latency, timeout, eviction, memory or security-key budget telemetry proven locally. No Redis cache hit/miss metric because no backend cache exists. |
| PostgreSQL query cost | PARTIAL | Hikari meters available; no production query latency or query count baseline. Admin REVIEW aggregation occurs only on admin page load. Query plan and index effectiveness under production volume remain unmeasured. |
| Hosted alerts and topology | DEFERRED | No external monitoring or alert destinations configured. Hosting, ingress, WAF and network DDoS acceptance remain separate gates. |

## Metrics and logs

Use low-cardinality labels: HTTP method, route template, status; job name and fixed outcome when future job instrumentation is approved. Never label by user, shop, booking, payment, refund, URL, search text, IP, email or exception message. Existing `http.server.requests` supplies request count, duration and status-based error rates. Existing Hikari meters supply pool state. No claim is made for booking contention, state-transition, payment-verification, webhook, notification or job outcome counters; those remain gaps in the findings register. The current administrator refund backlog fields are sampled on page load, not a continuously exported gauge.

Production uses structured JSON console logging; development/test include correlation ID in the pattern. Incoming correlation IDs are validated to prevent header/MDC injection. Background jobs have no incoming HTTP correlation ID; their durable claim IDs are internal state, and full cross-job correlation has not been implemented. Do not log credentials, tokens, OTP/MFA values, bodies, private documents, signed URLs, financial identifiers or personal data. Provider failure type is enough to distinguish classes of outage without echoing potentially sensitive provider messages. Synthetic log test proves redaction for the central unhandled error path; the remaining changed calls were source reviewed and compile verified.

## Financial and scheduled operations

Refund dispatch retains the Phase 08C durable REVIEW claim before provider POST and the policy that uncertain outcomes require reconciliation. Monitoring does not alter transaction boundaries. Existing admin finance cards cannot distinguish every provider failure mode; operators must reconcile REVIEW refunds before retry. Scheduled job inventory: `VisitExpiry.release`, `RefundQueue.dispatch`, `VisitNotifications.send`, `OfferCampaigns` and `SalonOffers` expiry, `MediaLibrary.sweep`, `VerificationDocuments.purge/reconcile`, `Retention.dispatch`, `AdminMfaReplacementCleanup`. Last success, duration, repeated failure and oldest pending work require bounded instrumentation in a later approved implementation; absence is explicit. No separate DB writes were added per job run.

## Health and dependency interpretation

Liveness answers whether the process is alive; readiness includes PostgreSQL and, in production, Redis. Redis is security critical for rate limiting and SMS spend limits, so failure remains fail closed. Database connection failures affect readiness and Hikari state. Public health omits component details. `/actuator/metrics` is not exposed publicly; the admin monitoring endpoint is in the protected `/api/v1/admin/**` namespace. A provider email/SMS outage does not restart the process through readiness. Production reverse proxy and network policy are not verified locally.

## Low-cost alert plan (proposal, not configured)

Use one grouped incident per condition and environment, with a 15-minute cooldown after notification; resolve only after two healthy evaluations. Start with backend readiness failing twice over 2 minutes (critical), DB or Redis unavailable for 2 minutes (critical), HTTP 5xx rate above 5% with at least 20 requests in 10 minutes (warning), any REVIEW refund older than 15 minutes or count above zero for 15 minutes (critical, operator reconciliation), failed settlement or payment review count above zero for 15 minutes (critical), notification backlog older than 30 minutes and scheduled job without success for two expected intervals (warning), and Hikari pending connections sustained for 5 minutes (warning). These are proposed investigation thresholds, not production SLOs or proof that infrastructure supports alert evaluation. Use an approved administrator operations channel; no email, SMS, webhook or paid service is configured. Free-tier instances may sleep; distinguish wake-up/region delay from steady application latency before paging.

## Future service boundary

The [booking extraction assessment](future-booking-service-extraction.md) keeps booking in the current transactional monolith. If separately approved later, give each service a stable identity, propagate validated correlation and standard trace context across HTTP/messages, and record service-specific route, job and payment/booking transition metrics with bounded tags. Keep independent liveness/readiness and correlate booking-payment/refund state without logging identifiers in metric labels. Micrometer's observation model can support OpenTelemetry later, but no collector, exporter or distributed service was introduced here.

## Closure criteria and limits

**Phase 08D LOCAL COMPLETE.** Final focused command: `mvn -q '-Dtest=Phase08dBaselineTest,UnexpectedExceptionLoggingTest,AdminInfrastructureControllerTest' -DforkCount=0 test`: 4 unique test methods, 4 successful executions, zero failures or errors. Across iterative passing runs: 4 unique methods, 10 successful executions (6 repeats); exploratory red and test-harness failure runs are excluded from successful counts. `mvn -q -DskipTests package` passed. `git diff --check` and `git diff --cached --check` passed at local verification; targeted sensitive-file scan found only the deliberate synthetic secret in the redaction test.

Gaps above are documented and not misreported as implemented. Hosted performance, ingress, production dashboards, alerts, financial provider acceptance, Phase 07 hosted settlement and synthetic administrator cleanup remain deferred. Production readiness remains blocked.
