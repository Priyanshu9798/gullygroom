create function reject_cancellation_policy_history_mutation() returns trigger language plpgsql as $$
begin
    raise exception 'Cancellation policy history is append-only' using errcode='23514';
end $$;
create trigger cancellation_policy_history_immutable
    before update or delete on cancellation_policy_history
    for each row execute function reject_cancellation_policy_history_mutation();

create table visit_refund_events (
    id bigserial primary key,
    payment text not null,
    visit uuid not null references gg_visits(id),
    old_status varchar(16),
    new_status varchar(16) not null,
    amount_paise bigint not null check (amount_paise>=0),
    reference text,
    actor bigint references users(id),
    reason varchar(64) not null,
    recorded_at timestamptz not null default clock_timestamp()
);
create index visit_refund_events_payment on visit_refund_events(payment,id);
insert into visit_refund_events(payment,visit,new_status,amount_paise,reference,reason)
select payment,visit,status,amount,reference,'MIGRATED_CURRENT_STATE' from visit_refunds;

create function record_visit_refund_event() returns trigger language plpgsql as $$
begin
    if tg_op='INSERT' then
        insert into visit_refund_events(payment,visit,new_status,amount_paise,reference,actor,reason)
        values(new.payment,new.visit,new.status,new.amount,new.reference,new.requested_by,
          coalesce(new.refund_basis,'REFUND_REQUEST'));
    elsif row(old.status,old.amount,old.reference,old.refund_basis)
       is distinct from row(new.status,new.amount,new.reference,new.refund_basis) then
        insert into visit_refund_events(payment,visit,old_status,new_status,amount_paise,reference,actor,reason)
        values(new.payment,new.visit,old.status,new.status,new.amount,new.reference,new.requested_by,
          coalesce(new.refund_basis,'REFUND_STATUS_CHANGE'));
    end if;
    return new;
end $$;
create trigger visit_refund_audit after insert or update on visit_refunds
    for each row execute function record_visit_refund_event();

create function reject_visit_refund_event_mutation() returns trigger language plpgsql as $$
begin
    raise exception 'Refund event history is append-only' using errcode='23514';
end $$;
create trigger visit_refund_events_immutable before update or delete on visit_refund_events
    for each row execute function reject_visit_refund_event_mutation();
