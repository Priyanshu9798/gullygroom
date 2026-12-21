# Phase 06 business rules

## Eligibility and review lifecycle

~~~mermaid
flowchart TD
    A[Online root reaches DONE] --> B{Linked candidate at actual completion?}
    B -->|No| X[No review]
    B -->|Yes| C[Customer confirms personal receipt]
    C --> D{Verified active customer, no conflict or restriction, under 720 hours?}
    D -->|No| X
    D -->|Yes| E[Independent salon and barber opportunities]
    E --> P[Published]
    P -->|Report only| P
    P -->|ADMIN decision| H[Hidden or removed]
    H -->|One author appeal| I[Submitted or under review]
    I --> J[Accepted, rejected or closed]
    J -->|Separate authorized restoration| P
    H -->|Authorized restoration| P
    P --> K[Deleted and consumed]
    H --> K
~~~

The database clock controls half-open submission and edit intervals. Publication is immediate. Edits before 48 hours after first publication leave replies in place and mark the review edited. Text is optional plain Unicode up to 500 code points. Rating must be a JSON integer from 1 through 5. A refund never proves or disproves completion. Identity, actual completion and restrictions govern eligibility. No organizer rating on behalf of guests. Historical receipts are not synthesized.

## Ratings and analytics

Actual stars are arithmetic means of eligible published ratings. Null and zero votes means unrated. Top rated uses (points + m times C) divided by (votes + m). C is the vote-weighted global mean for active salons, falling back to 3.0. reviews.prior-weight defaults to 10 and reviews.minimum-votes to 5. Ties break by votes, raw mean, then shop ID. Minimum stars uses the unrounded mean. Normal search includes unrated salons.

Owner reports use the address timezone, with Asia/Kolkata fallback. Personal reports use Asia/Kolkata. Inclusive date inputs become half-open instant boundaries. The last 7, 30 and 90 days include today. Custom periods cannot exceed 365 days. Lifetime and period counts, averages, star distribution and daily volume use original publication dates. Awaiting counts salon reviews without replies. Response rate is answered divided by total, undefined for zero reviews. Barber totals in owner reports are scoped to this salon. Personal reputation follows the verified user.

A repeat visit is a dual-confirmed, unrestricted visit preceded by another such visit for that customer at that salon. A returning customer counts once per bucket with at least one repeat visit. Trend buckets use completion day. Suppress buckets with fewer than reviews.minimum-cohort distinct customers, default and floor five. No causal attribution to reminders.

## Reminder policy

Both in-app choices default off. Customer receipt alone queues the opted-in review reminder for a verified eligible appointment. Performer confirmation remains an independent operational record. Rebooking reminders and repeat-visit analytics still require both confirmations. V27 creates no retrospective jobs. Committed rows become eligible immediately for review and 720 hours after completion for rebooking. Workers poll every 30 seconds, up to 25 jobs per pass. Each transaction claims work with SKIP LOCKED, rechecks preferences, account, completion and restrictions and writes at most one SKIPPED-delivery inbox item. No external channel is used. A rolled-back claim is retryable. Recoverable dispatch errors retry after five minutes up to three attempts. Inspect FAILED jobs before intervention.

An already consumed review suppresses the reminder. A newer proven visit supersedes rebooking. Active bookings, unready salons and the account cooldown (retention.cooldown-days, default 7) suppress that cycle. No indefinite repeats. Revocation suppresses waiting jobs and unread items, leaving appointment email alone. A notification links to the original appointment, whose live eligibility still governs actions.
