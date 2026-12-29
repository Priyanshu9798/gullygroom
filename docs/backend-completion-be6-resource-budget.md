# BE.6 illustrative resource budget

These are **estimates, not measurements or provider entitlements**. Assume 90% captured payments, 5% definite failure, 5% unresolved attempts, 3% refunds, 0.5% disputes, one owner per salon, ten active salons at 100 payments/day scaling linearly. Assume each payment creates one payment-required inbox row, captured payment one customer and one owner row, failure/pending one customer row, each refund two recipient rows, and one nonempty daily digest per salon. Email operations assume every eligible account has a verified address and email is enabled; actual rates may be lower. Administrator exceptions go to **every** currently eligible allowlisted MFA administrator, so their added row and email volume scales with the eligible administrator count and is not bounded by this table. Measure that fan-out and provider quota before enabling email.

| Payments/day | Estimated non-admin in-app rows/day | Estimated non-admin email attempts/day before retries | Owner digests/day | Comment |
| ---: | ---: | ---: | ---: | --- |
| 100 | about 295–310 | about 295–310 | up to 10 | Includes roughly 100 payment-required, 180 verified, 5 failed, 5 pending, 6 refund and 10 digest communications. |
| 1,000 | about 2,950–3,100 | about 2,950–3,100 | up to 100 | Linear model; actual pending email is suppressed when resolved before 15 minutes. |
| 10,000 | about 29,500–31,000 | about 29,500–31,000 | up to 1,000 | Existing booking email worker sends at most 20 per minute call and digest worker at most 20 per 15-minute pass; backlog and provider quotas require measured acceptance. |

The digest avoids an individual email per successful settlement. No Redis or new external service is used. One indexed previous-day settlement query runs per digest pass; each email claim rereads current owner eligibility. Provider-billed sends, SMTP limits, database latency, queue age and backlog drain time remain unmeasured.
