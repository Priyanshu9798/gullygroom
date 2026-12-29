# BE.6 refund status communication

`QUEUED`, `PENDING`, `REVIEW`, `PROCESSED` and `FAILED` are existing refund states. Transactional status triggers create scoped notices keyed by refund payment and event, with current state revalidation before email. Newer status obsoletes earlier transient notices. REVIEW email waits 15 minutes to avoid most normal durable pre-provider claims becoming confusing mail. An unresolved REVIEW still requires manual reconciliation before any provider retry. `PROCESSED` describes provider-confirmed processing, not bank arrival. Existing refund amount and provider reference are used; no financial calculation or provider operation was added.

The table currently keys one refund per payment. Independent multiple partial refunds for one payment are not supported by this model and were not invented in BE.6.
