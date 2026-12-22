# Phase 06 privacy and retention

The verified user links belong to a private receipt, never the public projection. The performer is the stable linked user captured at completion and separately affirmed, not a display name. Historical shop attribution survives staff moves. Unidentified guests, walk-ins and pre-migration completions receive no synthetic receipt.

## Data lifecycle

|Data|Removal and residual retention|
|---|---|
|Review|Author deletion clears text, rating and edit time, removes reply, reports and appeal, and retires managed assets in one transaction. The opportunity key remains consumed. The receipt, ID, publication time, revision and coded history persist. Legal minimization and retention deadlines require privacy sign-off.|
|Appeal and report|Restricted operational data until erasure. Audit stores action, moderator, prior and new state, timestamp, revision and coded reason without bodies. No evidence export.|
|Image|Post-publication only. Authorize pending, sanitize and normalize, upload through provider, verify target again, publish at most three ready images. Hidden or removed reviews block public reads. Deletion signals the existing retry worker. Failed deletions require reconciliation. No promise of instant removal of downloaded data, provider backups or old copies.|
|Favourites|Account-scoped customer membership and salon IDs persist until removal or applicable account deletion. Inactive targets remain removable. Anonymous HTTP selections are transient, mock-mode legacy storage is never imported into accounts.|
|Notifications|Optional consent and durable cycle state persist. Opt-out suppresses waiting work and unread optional notifications. Previously read notifications cannot be unseen. No owner marketing permissions.|
|Logs and backups|Keep local test logs outside Git. Do not record bodies or keys in custom application logs. Restrict diagnostic access. Backups, provider retention, incident holds, restore-time erasure reconciliation and purge schedules require an approved operations policy.|

No automatic global account erasure was added. Receipt, review history and existing booking foreign keys require an explicit retention-aware account lifecycle. Users should avoid including identifying content in public reviews and photos. The fixed private JPEG preview currently uses the provider adapter’s bounded 256px transformation. Live ingestion remains disabled.

## Production launch decision required for account deletion

Launch remains blocked on an approved account-erasure policy and a tested implementation. Account deactivation and deleting a review do not erase an account. Do not hard-delete referenced users or silently cascade through booking records. V25 references the administrator who made a fraud decision. V26 also references the reversing administrator. The decision UUID, case link, both actors and timestamps need an approved retention and pseudonymization policy. Reversing a decision does not authorize erasing the audit trail.

Before launch, the product and privacy owners must approve the following decisions with operations.

- Decide whether to erase or irreversibly anonymize authored ratings, replies and reports. Define how public aggregates change and whether any minimal duplicate-prevention record may remain.
- Define deletion deadlines for favourites, preferences, pending jobs, inbox data, originals, derivatives and cached copies. Include provider failure retries and verification.
- Specify which booking, payment, dispute and fraud records may be retained, for what purpose, by whom and for how long. Decide how recipient, performer and administrator identifiers will be detached or pseudonymized, including any exception for an active hold. A case UUID is linkable data. Keep evidence outside this application in restricted case storage.
- Assign responsibility for authenticated deletion requests, backup expiry, erasure replay after restore, hold release and evidence of completion. Test customer, linked staff and administrator deletion with populated foreign keys before sign-off.

No retention period or legal exception is assumed here. V25 does not implement account erasure.
