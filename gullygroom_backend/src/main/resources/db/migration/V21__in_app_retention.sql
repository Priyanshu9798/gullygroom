alter table booking_preferences
 add column review_opt_in boolean not null default false,
 add column rebook_opt_in boolean not null default false;

create table retention_jobs (
    visit uuid not null references review_receipts,
    kind text not null check(kind in ('REVIEW','REBOOK')),
    primary key(visit,kind),
    due timestamptz not null,
    attempts integer not null default 0 check(attempts between 0 and 3),
    status text not null default 'WAITING' check(status in ('WAITING','DONE','SUPPRESSED','FAILED'))
);
create index retention_due on retention_jobs(due,visit) where status='WAITING';
create index receipt_cycle on review_receipts(recipient,shop,completed desc);
create index inbox_cooldown on booking_inbox(recipient,created desc) where event='REBOOK';

create function enqueue_retention() returns trigger language plpgsql as $$
begin
    insert into retention_jobs(visit,kind,due)
    select new.visit,k.kind,k.due from booking_preferences p
    cross join lateral (values ('REVIEW',p.review_opt_in,clock_timestamp()),
      ('REBOOK',p.rebook_opt_in,new.completed+interval '720 hours')) k(kind,enabled,due)
    where p.recipient=new.recipient and k.enabled
    on conflict do nothing;
    return new;
end $$;
create trigger retention_after_proof after update on review_receipts
for each row when ((old.received is null or old.performed is null)
 and new.received is not null and new.performed is not null and not new.restricted)
execute function enqueue_retention();
