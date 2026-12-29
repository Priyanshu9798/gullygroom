# Backend completion sequence after BE.1/BE.2 audit

BE.1 **Runtime health — BLOCKED:** initial free memory was 0.55 GiB, loopback PostgreSQL/Redis were closed and port 8080 occupied. On the second preflight, the user reported Docker working in their PowerShell, but Codex Docker access was permission denied and free host RAM was 0.64 GiB. Port 8081 is available. Next: follow the [second-laptop handoff](backend-completion-second-laptop-handoff.md) for an isolated sequential run; compile, start, verify Flyway/health/readiness and shut down. Do not use hosted substitutes.

BE.2 **Feature/API audit — SOURCE COMPLETE, RUNTIME PARTIAL:** 205 mapping rows across 37 REST controllers; source risks and gaps documented. No live endpoint or test execution in this audit. Revisit annotations/service traces with running role journeys.

BE.3 **Notification security and templates:** first reproduce and fix current-role recipient leakage; decide customer/owner/staff/admin event policy and branded template contract. Preserve in-app transactional event creation.

**BE.3 source status:** the approved V52 function replacement, delayed recipient policy, inbox current-authority filter and shared role-specific templates are implemented locally with 23 prepared test methods. Compilation, migration, runtime and provider acceptance are NOT EXECUTED on this low-memory laptop. Promotional preference/API/schema and new event fan-out remain later decisions.

BE.4 **Offer notifications:** after BE.3, approve promotion consent/audience and schema; implement bounded, revalidated favourite/admin campaign fan-out. No draft/expired send.

BE.5 **Invitation OTP:** after user confirms the active invitation contract, migrate only manually entered opaque invitation code to secure six-digit challenge. Existing account/visit OTP stays. Requires compatibility and abuse tests.

BE.6 **Financial notifications:** after authoritative transition/recipient policy, fill payment/refund/settlement/dispute gaps. Preserve server-side verification and durable refund REVIEW claim; hosted financial acceptance remains separate.

**BE.6 source status:** V57 scoped payment/refund/failed-or-reversed-settlement/dispute lifecycle intents, 15-minute pending/REVIEW delay, payment receipt copy, and prior-day 09:00 IST owner digest are prepared locally. Seventeen new named tests (15 backend, 2 frontend) are NOT EXECUTED. Remaining BE.6 gaps include administrator inbox pagination, recovery after the three-day digest catch-up limit and detailed owner settlement destination. Do not call BE.6 complete or production ready. BE.7 source is prepared but unverified; see the BE.7 report and acceptance ledger.

BE.7 **Delivery reliability:** measure queue age, worker failure, provider timeout/duplicate window and quota; add bounded recovery/alerting if justified. Reuse PostgreSQL where suitable; keep security Redis isolated.

BE.8 **Regression and HTTP verification:** with safe local stack and mock providers, run auth/tenant, salon, booking, concurrency, finance, offer, inbox, jobs, media, migration and recovery suites sequentially. Record unique test identities separately from repeated executions. Exercise real local HTTP synthetic-role journeys; no production sends.

**BE.8 next-phase planning:** [scope, dependencies, risks and acceptance](backend-completion-be8-scope.md) are prepared. Do not start BE.8 until the BE.7 source and its pending acceptance are handed off in a safe isolated environment. This roadmap sequence does not mark BE.3-BE.7 complete.

BE.9 **Outstanding work and hosting readiness:** reconcile every gate, run authorized hosted acceptance separately, close only with evidence. Security ingress, CI, recovery, finance, observability, browser and performance remain open.

BE.10 **Checkpoint/hosting preparation:** only after a separate request; do not stage/commit or deploy in this audit. Frontend Phase 10H remains deferred. No backend feature implementation is authorized by BE.1/BE.2.

**Pre-verification source freeze proposal (unexecuted):** On `feature/preverification-source-quality`, approved PV.2-PV.7 and the final customer-safe quote/appointment projection are source-prepared. Internal commission, platform revenue and financial policy fields are omitted from prepared customer responses while public liability fields and hold inputs remain; owner rows retain authorized values. Fixed-label handled request, payment verification result, booking/digest delivery and expiry/refund job instrumentation is prepared. Administrator inbox pagination and chair-stage hook correction remain in the development diff. Precise near-me is deferred because public coordinates and query-log privacy are unverified. No new cancellation quote, sitemap, hosted canonical origin, public metrics endpoint, discovery index or cache migration is claimed. See [the PV report](preverification-feature-completion.md) and [unexecuted ledger](preverification-feature-test-ledger.csv). V52-V58 migrations, source compilation, role-specific contracts, Android DTO compatibility, discovery SQL, regression, local HTTP and provider isolation acceptance await the capable second laptop. BE.3-BE.7 remain PARTIAL; BE.8 has not started; Android development remains deferred. The master register retains 62 entries and 33 production blockers. Feature freeze means optional feature additions pause; it is not verification or production readiness.

**BE.4 source status:** V53/V54, preference API, publication trigger, bounded fan-out, separate promotional inbox/email worker, unsubscribe confirmation, customer settings and offer detail are prepared locally. User approved customer-fee-waiver-only platform promotions and conditional salon terms with final eligibility at booking quote. Nine backend and six frontend tests are prepared; zero executed. Flyway, HTTP, browser and provider acceptance remain pending. BE.5 has not started.
