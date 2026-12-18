alter table shops add slot_minutes int not null default 15 check(slot_minutes in (5,10,15,20,30,60)),
 add notice_minutes int not null default 20 check(notice_minutes between 0 and 1440),
 add advance_days int not null default 14 check(advance_days between 1 and 90),
 add grace_minutes int not null default 10 check(grace_minutes between 10 and 15);
alter table gg_visits add fingerprint text, add additional boolean not null default false,
 add reason varchar(300), add actor bigint references users(id), add proposed timestamptz,
 add estimate timestamptz, add source text not null default 'ONLINE',
 add group_id uuid references gg_visits(id), add guest varchar(80), add phone varchar(20), add method varchar(30),
 alter column customer drop not null;
-- Replace V6 checks by definition because PostgreSQL generates names for anonymous constraints.
do $$
declare c record;
begin
 for c in select conname from pg_constraint where conrelid='gg_visits'::regclass and
 (contype='x' or (contype='c' and pg_get_constraintdef(oid) ~ '(state|token)')) loop
 execute format('alter table gg_visits drop constraint %I',c.conname);
 end loop;
end $$;
alter table gg_visits
 add check(state in ('REQUESTED','PAY','CONFIRMED','CHECKED_IN','IN_PROGRESS','DONE','DECLINED','EXPIRED','CANCELLED','NO_SHOW')),
 add check(source in ('ONLINE','GROUP','WALK_IN','OFFLINE')),
 add check((source='ONLINE')=(customer is not null)),
 add check((source='GROUP')=(group_id is not null)),
 add check(token between 0 and 1000000 and (source<>'ONLINE' or token>=100)),
 add check(source<>'ONLINE' or state not in ('CONFIRMED','CHECKED_IN','IN_PROGRESS','DONE','NO_SHOW') or payment is not null),
 add exclude using gist(staff with =,tstzrange(starts,released,'[)') with &&) where(state not in ('DECLINED','EXPIRED','CANCELLED','NO_SHOW')),
 add exclude using gist(chair with =,tstzrange(starts,released,'[)') with &&) where(state not in ('DECLINED','EXPIRED','CANCELLED','NO_SHOW')),
 add exclude using gist(customer with =,tstzrange(starts,finishes,'[)') with &&) where(state not in ('DECLINED','EXPIRED','CANCELLED','NO_SHOW'));
create index visit_expiry on gg_visits(deadline) where state in ('REQUESTED','PAY');
create index visit_group on gg_visits(group_id);
create index visit_staff on gg_visits(staff,starts);
create table visit_items(visit uuid references gg_visits, position int, service bigint references shop_services,
 name text not null, price numeric(12,2) not null, duration int not null, buffer int not null, primary key(visit,position));
insert into visit_items select v.id,0,v.service,s.name,v.price,extract(epoch from finishes-starts)/60,
 extract(epoch from released-finishes)/60 from gg_visits v join shop_services s on s.id=v.service;
create table visit_history(seq bigserial primary key,visit uuid references gg_visits,prior text,state text,actor bigint references users,
 reason text,starts timestamptz,recorded timestamptz default clock_timestamp());
create index visit_events on visit_history(visit,seq);
insert into visit_history(visit,state,starts,reason) select id,state,starts,'V6 import' from gg_visits;
create function record_visit() returns trigger language plpgsql as $$
begin
 if tg_op='UPDATE' and old.state<>new.state and not (
 (old.state='REQUESTED' and new.state in ('PAY','DECLINED','EXPIRED','CANCELLED')) or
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
create trigger visit_events after insert or update on gg_visits for each row execute function record_visit();
