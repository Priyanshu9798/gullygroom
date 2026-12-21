-- Retain every V25 incident and allow a later independent case on the same visit.
alter table review_fraud_restrictions
    drop constraint review_fraud_restrictions_pkey,
    add column decision uuid default gen_random_uuid() primary key,
    add column reversed_by bigint references users(id),
    add column reversed_at timestamptz,
    add column reversal_reason text,
    add constraint complete_reversal check (
        (reversed_by is null and reversed_at is null and reversal_reason is null)
        or (reversed_by is not null and reversed_at is not null and reversal_reason is not null
            and reversal_reason in ('WRONG_VISIT','CASE_OVERTURNED','EVIDENCE_CORRECTED'))
    );
create unique index one_active_restriction on review_fraud_restrictions(visit) where reversed_at is null;
-- Only pending jobs explicitly stopped by this incident can resume.
alter table retention_jobs add column suppressed_by uuid references review_fraud_restrictions(decision);
