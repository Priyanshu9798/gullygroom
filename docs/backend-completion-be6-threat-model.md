# BE.6 financial notification threat review

| Threat | Source control | Residual evidence needed |
| --- | --- | --- |
| Forged success or duplicate webhook receipt | Server signature/fetch, `visit_webhooks`, captured attempt and inbox unique key | Mocked webhook race and receipt count integration tests |
| Premature/contradictory status | Current-state delivery policy, 15-minute pending/REVIEW delay and obsolete transient rows | Payment/expiry and refund worker race tests |
| Cross-customer or cross-salon leak | Current role plus visit/shop owner checks on creation, reads and delivery | Negative HTTP tests with two customers and two owners |
| Staff financial leak | No new STAFF financial event; amount API only for CUSTOMER/OWNER | Staff response and UI tests |
| Stale administrator privilege | Current active account, allowlist and enabled MFA checks | Removed-admin delivery test and actual admin session test |
| Untrusted link or HTML injection | Shared email template escapes values and validates action origin; admin email has no link | Rendering and unsafe URL tests |
| Duplicate refund POST from notification | Notification code has no provider operation; durable REVIEW claim remains in RefundQueue | Existing refund crash/timeout tests |
| Incorrect settlement total | Separate integer paise sums by current status; unique owner/shop/day snapshot | PostgreSQL boundary, late update and concurrent generation tests |
| Email accepted then worker interruption | Existing lease has no provider exactly-once guarantee | BE.7 provider-delivery investigation |
| Administrator fan-out | Active allowlist and MFA scope; every eligible administrator receives an alert; digest generation is capped at 50 groups and digest sends at 20 per pass | Measure allowlist size, email quota, representative backlog and delivery latency before enablement |

Source inspection is not runtime acceptance. All named tests are pending execution.
