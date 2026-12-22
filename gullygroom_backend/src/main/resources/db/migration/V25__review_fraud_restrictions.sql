-- A decision applies to the receipt, including subjects not yet published.
create table review_fraud_restrictions (
    visit uuid primary key references review_receipts(visit),
    actor bigint not null references users(id),
    case_reference uuid not null,
    decided_at timestamptz not null default clock_timestamp(),
    reason text not null default 'INDEPENDENTLY_CONFIRMED_FRAUD'
        check (reason='INDEPENDENTLY_CONFIRMED_FRAUD')
);
