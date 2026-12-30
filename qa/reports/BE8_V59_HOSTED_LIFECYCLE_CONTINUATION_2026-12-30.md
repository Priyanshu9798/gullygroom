# BE.8 Development booking continuation — 30 December 2026

Scope: hosted Development V59 only, using the deployed backend image from source `d438ebb863d1f0698776499ca13881aaa3173c35`. No application source, migration, hosted configuration, provider setting, Cloudflare route or Production resource changed. All booking actors below are synthetic.

## Executed hosted cases

| Case | HTTP and database evidence | Result |
|---|---|---|
| New booking | Customer A slot search 200, 34 times; booking POST 200; new visit `6c36ebe8-ce62-4691-b268-e44c90ecfa7a` in `REQUESTED`, shop 1, staff 2, customer 1 | Pass |
| Cross-account action | Customer B cancellation returned 403; visit remained `REQUESTED` | Pass |
| Owner acceptance | Owner A approval returned 200; visit became `CONFIRMED` | Pass |
| Cross-account reschedule | Customer B returned 403; visit remained `CONFIRMED` | Pass |
| Customer reschedule | Customer A returned 200; visit remained `CONFIRMED` and start changed from 03:30 to 04:00 UTC on 2 January 2027 | Pass |
| Customer cancellation | Customer A returned 200; visit became `CANCELLED` | Pass |
| Concurrent same-slot holds | Separate Customer A/B sessions submitted competing one-shot holds. One returned 200 and was stored as `REQUESTED`; the other returned 409 with no row. Winning hold cancellation returned 200; row became `CANCELLED`. | Pass for one two-client race |
| Cold start before authentication | Initial direct readiness and both custom-domain status requests returned 503; one bounded retry returned 200 JSON on all three. | Recovery observed |

Evidence: `qa/evidence/be8-v59-hosted-lifecycle-2026-12-30.json`, `qa/evidence/be8-v59-hosted-booking-race-2026-12-30.json`, `qa/evidence/be8-v59-hosted-readiness-retry-2026-12-30.json`. The prior readiness evidence file remains intact.

## Remaining lifecycle and performance

Check-in and completion of the confirmed synthetic booking cannot be performed on 30 December: the selected appointment is on 2 January, and the application correctly enforces check-in no earlier than 30 minutes before start and start no earlier than appointment time. Customer check-in also needs a verified mobile number and an OTP delivered by the SMS provider; hosted SMS dispatch is disabled. A completed customer visit is needed for a true hosted review. These cases remain unexecuted, not passed. Staff assignment as an owner mutation and sustained or multi-instance contention also remain open; the two-client race does not establish those cases.

The earlier slot-fix removed 34 repeated introductory-waiver checks. A post-fix hosted sample took 4,253 ms. A new bounded authenticated timing attempt passed CSRF and login but the first `/visits/slots` response body exceeded the 30-second client deadline. Immediate follow-up found Customer-domain status 200 JSON in 1,788 ms and direct AppSail readiness 200 JSON in 353 ms. See `qa/evidence/be8-v59-hosted-slot-timeout-recurrence-2026-12-30.json`. This is a confirmed intermittent slot latency failure. It is not evidence of another general cold start. Source inspection shows several sequential database lookups in `Allocation.find` and `PricingService.introductoryEligibility`, but neither their individual hosted timings nor the timed-out request trace is available. No speculative query or pool change was made. Required next evidence: AppSail request correlation and duration, SQL timing/slow query trace, Neon query activity and pool metrics for the failing request, then one focused correction and repeat of the same timed case through the website.

## OTP, notifications and financial safety

Existing focused local evidence covers registration/OTP/auth (1 integration case), notification policy (21 cases), and mocked refund/settlement/email-worker paths (4 cases), all previously passed without real provider calls. They were not rerun because application source is unchanged. Hosted email/SMS provider dispatch remains disabled. Hosted OTP delivery and notification recovery have not passed. Invitation notification jobs remain in `REVIEW` and booking inbox rows remain `PENDING`; none is represented as delivered. Hosted payment, refund and settlement transitions with a verified capture-only provider remain unexecuted. No real financial transaction was initiated and no automatic financial retry was added.

**Environment variables requiring a change now: none.** Keep `SPRING_PROFILES_ACTIVE=prod`, `SPRING_FLYWAY_ENABLED=false`, the verified `/neondb_v59` target, isolated V59 Redis credentials, `EMAIL_PROVIDER=none`, `SMS_PROVIDER=none`, `SMS_ENABLED=false`, `BOOKING_EMAIL_ENABLED=false`, and Razorpay credentials unset. Do not switch a provider setting until a reviewed capture-only adapter and a non-sending fixture are deployed and verified. No manual variable change can by itself make hosted OTP or mocked financial delivery safe.

## Artifact and dependency audit

Read-only Docker inventory shows the current `gullygroom-backend:be8-v59-slotfix` image and prior `gullygroom-backend:be8-v59` image, plus Node 22, PostgreSQL 17/18, Trivy, Redis and Testcontainers helper images; no containers were running. Both backend tar archives, prior Slate ZIPs, generated test logs, helper scripts and build outputs are present under ignored `.release-be8`. The two Docker tags represent current and rollback candidates; all preserved. PostgreSQL 18 and Redis are used by focused acceptance; the other base/tool images may support repeat builds or scans. Source, migration, encrypted backup, QA and rollback artifacts were not removed. No file or dependency had sufficiently established non-use to justify deletion during this checkpoint.

## Open acceptance and next actions

Keep `GG-OUT-002`, `GG-OUT-003`, `GG-OUT-008`, `GG-OUT-056`, `GG-OUT-060`, `GG-OUT-061` and `GG-OUT-062` open. Obtain the AppSail slot-request trace and optimize only the measured bottleneck. Test owner-to-staff assignment with negative foreign-owner checks. At the actual appointment window, test check-in, start, finish and review with an approved non-sending OTP fixture. Test notification crash-gap recovery and mocked payment/refund/settlement in an isolated provider fixture. Retain the full route matrix and Production gates as open. No full regression suite or backend rebuild was warranted by this evidence-only checkpoint.
