# BE.4 resource budget — estimates only

Assumptions: all listed customers are existing publication-time recipients, 100 IDs scanned per database transaction, one fan-out batch/minute, up to 20 promotional provider calls/minute, all recipients consent to email, and no retries or competing workloads. These are configured defaults, not measured capacity or free-tier entitlements.

| Eligible customers | Fan-out batches | In-app rows | Maximum initial email calls | Fan-out floor | Email floor |
| ---: | ---: | ---: | ---: | ---: | ---: |
| 100 | 1 | 100 | 100 | 1 minute | 5 minutes |
| 1,000 | 10 | 1,000 | 1,000 | 10 minutes | 50 minutes |
| 10,000 | 100 | 10,000 | 10,000 | 100 minutes | 500 minutes |

The fan-out path uses roughly three campaign/recipient database statements per batch plus one completion check. Email attempts use roughly one claim, one eligibility read, one token insert and one state update each; actual commands, provider quotas, query plans, backlog age and memory remain unmeasured. A large campaign can last many hours at these conservative defaults. Do not enable hosted sending before quota, latency and alert review.
