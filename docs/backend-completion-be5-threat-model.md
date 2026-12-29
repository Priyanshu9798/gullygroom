# BE.5 invitation threat model — source prepared, not validated

| Threat | Prepared control | Remaining evidence |
| --- | --- | --- |
| Guess six-digit code | Invitation UUID plus purpose/context-bound HMAC; five failures per generation; account and trusted-IP limits; 10-minute lifetime. | Rate-limit negative HTTP tests and concurrent failure accounting. |
| Replay or superseded code | Row lock, generation-bound verifier, consumption timestamp, old queued-job suppression. | Concurrent resend/accept tests. |
| Cross-account or cross-salon redemption | Current STAFF role, ACTIVE/verified matching email, current OWNER relationship and active salon checked at answer and delivery. | Tenant A/B and role-change tests. |
| Legacy token provisions verified STAFF | Public route and service method removed; V55 invalidates pending pre-migration rows. | Migration and negative HTTP tests. |
| Outbox or backup leak | Separate AES-256-GCM key; AAD binds job/context; ciphertext cleared at terminal state; no plaintext generic payload. | Tamper tests, key custody, backup retention verification. |
| Duplicate or obsolete email | Unique generation/event job, bounded claim, no blind retry after uncertain outcome, immediate pre-send revalidation. | Race and provider-contract tests; in-flight external send cannot be cancelled atomically. |
| Key loss or rotation | Missing/invalid key fails startup, unsupported version enters REVIEW, replacement OTP after rotation. | Operational rotation exercise; old-key availability policy. |
| Resource exhaustion | Batch cap 20, poll cadence, bounded cleanup, Redis and DB throttles. | Workload measurement and provider quota check. |

Sensitive values must not appear in logs, API responses, support exports or marketing payloads. A job already claimed may deliver an invalidated code; acceptance still rejects it. REVIEW is an operational state, not evidence of non-delivery. No local runtime or hosted provider acceptance has been performed.
