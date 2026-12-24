do $$ declare c text; begin
    select conname into c from pg_constraint where conrelid='gg_visits'::regclass
      and pg_get_constraintdef(oid) like '%token >= 100%';
    if c is not null then execute format('alter table gg_visits drop constraint %I',c); end if;
    select conname into c from pg_constraint where conrelid='gg_visits'::regclass
      and pg_get_constraintdef(oid) like '%payment IS NOT NULL%';
    if c is not null then execute format('alter table gg_visits drop constraint %I',c); end if;
end $$;
alter table gg_visits add constraint gg_visits_token_range_check check(token between 0 and 1000000);
alter table gg_visits add constraint gg_visits_online_payment_required check(
    source<>'ONLINE' or state not in ('CONFIRMED','CHECKED_IN','IN_PROGRESS','DONE','NO_SHOW')
    or payment is not null or token=0
);

create or replace function record_visit() returns trigger language plpgsql as $$
begin
 if tg_op='UPDATE' and old.state<>new.state and not (
 (old.state='REQUESTED' and new.state in ('PAY','CONFIRMED','DECLINED','EXPIRED','CANCELLED')) or
 (old.state='PAY' and new.state in ('CONFIRMED','EXPIRED','CANCELLED')) or
 (old.state='CONFIRMED' and new.state in ('CHECKED_IN','NO_SHOW','CANCELLED')) or
 (old.state='CHECKED_IN' and new.state='IN_PROGRESS') or
 (old.state='IN_PROGRESS' and new.state='DONE')) then
 raise exception 'Invalid appointment transition' using errcode='23514';
 end if;
 if tg_op='INSERT' or (old.state,old.starts,old.proposed,old.estimate) is distinct from (new.state,new.starts,new.proposed,new.estimate) then
 insert into visit_history(visit,prior,state,actor,reason,starts) values(new.id,old.state,new.state,new.actor,new.reason,new.starts);
 end if;
 return new;
end $$;
