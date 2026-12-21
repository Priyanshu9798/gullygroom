# Phase 06 security review

This is a local authorization and functional review. Production configuration, live providers and hosted network controls were not exercised.

|Actor|Permitted|Denied by design|
|---|---|---|
|Public|Eligible public review projections, active salon photos through gated read|Private visit, preferences, favourites, reports, evidence|
|Active verified CUSTOMER|Confirm own root receipt, submit independent ratings after confirming receipt, manage own content, own favourites and optional inbox preferences|Another customer, unidentified guest, appointment owner without personal confirmation|
|Linked active barber including owner-barber|Confirm personal performance for the captured candidate, personal reputation|Performance for another staff member, customer-only writes|
|Receptionist|Existing permitted booking operations|No new review authority by virtue of reception|
|Current owner|Original salon reports and reply management|Other shops, modifying or suppressing customer reviews|
|Active ADMIN|Review queue, audited moderation and appeal decisions|Customer authorship and barber confirmation on others’ behalf|

The user explicitly approved all current ADMIN accounts as the Super Admin equivalent. Verify the real administrator roster before accepting deployment. Public data includes a random review ID, sanitized first name and last initial or Customer, publication data, rating and submitted public text. No receipt, user ID, contact profile or payment details are part of that projection. User-submitted text can itself contain personal data. React renders text literally, never as raw HTML. Owner and personal analytics exclude contact data. Suppression is not differential privacy.

The existing authenticated request client retains CSRF token acquisition, credential renewal and logout cache clearing. VisitLimits applies the existing booking rate rule to reputation writes in a separate per-actor bucket. Reports have an additional ten-per-hour database check and one-report uniqueness. Redis failure does not authorize bypass. Booking allocation, payment and refund code remain separate.

## Integrity review

- ReviewService derives candidate rights from JWT identity, verified user status, actual DONE history and personal receipt. Refuse current owner and known team conflicts. No payment check creates eligibility. A restricted receipt blocks publication and aggregate inclusion.
- ReviewDiscussion locks the target and uses revisioned transitions. Reports alone never change visibility. A decision requires a coded reason. Appeal acceptance cannot publish by itself. Duplicate creation and appeal writes are guarded by PostgreSQL.
- MediaLibrary uses the authenticated actor for issuance, upload and publication. Raw provider identifiers and signing material stay server-side. A private preview requires the uploader. Gated public delivery depends on current visibility. No new direct upload flow.
- Booking preferences are scoped to the caller. Revocation and dispatch both lock the preference row. Claim rollback leaves durable work available, and the existing inbox unique key prevents duplicate insertion.

## Residual risks

Self-attestation cannot independently identify colluding accounts or detect coordinated fraud. The restricted flag is a gate, not a fraud detection system. No adjudication source was wired to automatically classify fraud. Retired or unlinked membership may prevent a candidate from reaching their visit. Owner, customer and admin actions still need operational review for role changes while requests are in flight. No general-purpose moderation access to private source media was added. Opening a reported-photo panel requires an active ADMIN, an open report or hidden/removed review, a matching review and asset, the original actor and shop, and a READY asset. Delivery uses a private no-store JPEG without a provider URL. Media cache proof and end-to-end Redis outage coverage remain incomplete.

## PR 6 concurrency and quota review

Editing, moderation, deletion and review media mutations lock the receipt before the review. Provider I/O occurs outside those transactions. Finalization rechecks access under lock, and a denied claimed upload is retired for cleanup. Restriction and reversal serialize on the same receipt. Customer deletion remains possible during restriction. Operational reservations lock the salon. Review reservations use a separate per-salon transaction advisory lock across customers. Only signed public variants are eligible for public directory display. Private and gated review delivery remain no-store.
