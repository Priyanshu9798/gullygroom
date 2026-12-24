create table financial_journals (
    id bigserial primary key,
    event_key varchar(160) not null unique,
    visit uuid not null references gg_visits(id),
    payment text not null,
    kind varchar(32) not null check (kind in ('CAPTURE','LATE_CAPTURE','REFUND','LEGACY_REFUND')),
    amount_paise bigint not null check (amount_paise > 0),
    created_at timestamptz not null default clock_timestamp()
);

create table financial_entries (
    id bigserial primary key,
    journal_id bigint not null references financial_journals(id),
    account varchar(40) not null check (account in (
      'PLATFORM_CASH','SALON_PAYABLE','CUSTOMER_FEE_REVENUE','COMMISSION_REVENUE',
      'REFUND_PAYABLE','REFUND_EXPENSE'
    )),
    side varchar(3) not null check (side in ('DR','CR')),
    amount_paise bigint not null check (amount_paise > 0),
    unique(journal_id,account,side)
);

create index financial_journal_visit on financial_journals(visit,created_at desc);

create function assert_financial_journal_balanced() returns trigger language plpgsql as $$
declare journal bigint;
declare debits bigint;
declare credits bigint;
begin
    journal := coalesce(new.journal_id, old.journal_id);
    select coalesce(sum(amount_paise) filter(where side='DR'),0),
           coalesce(sum(amount_paise) filter(where side='CR'),0)
      into debits,credits from financial_entries where journal_id=journal;
    if debits<>credits or debits=0 then
        raise exception 'Financial journal is not balanced' using errcode='23514';
    end if;
    return null;
end $$;

create constraint trigger financial_journal_balanced
    after insert or update or delete on financial_entries
    deferrable initially deferred for each row execute function assert_financial_journal_balanced();

create function reject_financial_ledger_mutation() returns trigger language plpgsql as $$
begin
    raise exception 'Financial ledger is append-only' using errcode='23514';
end $$;

create trigger financial_journals_immutable before update or delete on financial_journals
    for each row execute function reject_financial_ledger_mutation();
create trigger financial_entries_immutable before update or delete on financial_entries
    for each row execute function reject_financial_ledger_mutation();
