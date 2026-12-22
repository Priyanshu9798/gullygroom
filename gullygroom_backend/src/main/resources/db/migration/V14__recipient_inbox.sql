create table booking_inbox (
 id bigserial primary key, recipient bigint not null references users, shop bigint not null,
 visit uuid not null, foreign key(shop,visit) references gg_visits(shop,id),
 audience text not null, event text not null, occurrence text not null,
 title text not null, message text not null, metadata jsonb not null,
 created timestamptz not null default clock_timestamp(), read_at timestamptz, obsolete boolean not null default false,
 delivery text not null default 'PENDING' check(delivery in ('PENDING','SENDING','ACCEPTED','FAILED','SKIPPED')),
 attempts integer not null default 0, retry_at timestamptz not null default now(), claim uuid,
 provider_id text, accepted_at timestamptz, unique(recipient,visit,event,occurrence)
);
create index inbox_page on booking_inbox(recipient,id desc) where not obsolete;
create index inbox_unread on booking_inbox(recipient,created) where read_at is null and not obsolete;
create index inbox_retry on booking_inbox(retry_at,id) where delivery in ('PENDING','SENDING') and not obsolete;
create index inbox_visit on booking_inbox(visit,event);
create table booking_preferences(recipient bigint primary key references users, reminder_email boolean not null default true);
create sequence booking_occurrences;

-- Preserve the old customer timeline as read history without replaying old emails.
insert into booking_inbox(recipient,shop,visit,audience,event,occurrence,title,message,metadata,created,read_at,delivery)
select v.customer,v.shop,v.id,'CUSTOMER','HISTORY',n.id::text,'Previous appointment update',n.event,
 jsonb_build_object('starts',v.starts),n.created,n.created,'SKIPPED'
from visit_notifications n join gg_visits v on v.id=n.visit where v.customer is not null;

create function booking_event(appointment uuid,kind text,version_key text,previous_staff bigint default null)
returns void language plpgsql as $$
declare heading text;
begin
 heading=case kind
 when 'REQUESTED' then 'Appointment requested'
 when 'APPROVED' then 'Request approved'
 when 'PAYMENT_REQUIRED' then 'Payment required'
 when 'PAYMENT_FAILED' then 'Payment failed'
 when 'CONFIRMED' then 'Appointment confirmed'
 when 'CANCELLED' then 'Appointment cancelled'
 when 'DECLINED' then 'Request declined'
 when 'RESCHEDULED' then 'Appointment rescheduled'
 when 'PROPOSED' then 'New time proposed'
 when 'REASSIGNED' then 'Barber assignment changed'
 when 'REMINDER' then 'Upcoming appointment'
 when 'CHECKED_IN' then 'Customer checked in'
 when 'DONE' then 'Service completed'
 when 'REFUND_PROCESSED' then 'Refund processed'
 when 'REFUND_FAILED' then 'Refund needs attention'
 when 'EXPIRED' then 'Reservation expired'
 else null end;
 if heading is null then return; end if;
 insert into booking_inbox(recipient,shop,visit,audience,event,occurrence,title,message,metadata)
 select distinct on (r.uid) r.uid,v.shop,v.id,r.audience,kind,version_key,heading,
 s.name||' · '||to_char(coalesce(case when kind='PROPOSED' then v.proposed end,v.starts) at time zone 'Asia/Kolkata','DD Mon YYYY HH24:MI')||' IST',
 jsonb_build_object('starts',v.starts,'state',v.state,'proposed',v.proposed)
 from gg_visits v join shops s on s.id=v.shop
 left join gg_visits parent on parent.id=v.group_id
 cross join lateral (
 select coalesce(v.customer,parent.customer) uid,'CUSTOMER' audience,1 priority where kind not in ('CHECKED_IN','REFUND_FAILED')
 union all select s.owner_user_id,'OWNER',2 where kind in ('REQUESTED','CONFIRMED','CANCELLED','RESCHEDULED','REASSIGNED','REMINDER','CHECKED_IN','REFUND_PROCESSED','REFUND_FAILED','EXPIRED')
 union all select t.user_id,case when t.id=v.staff then 'STAFF' when t.id=previous_staff then 'PREVIOUS' else 'RECEPTION' end,3
 from shop_staff t where t.shop_id=v.shop and t.status='ACTIVE' and (
 (t.id=v.staff and kind in ('CONFIRMED','CANCELLED','RESCHEDULED','REASSIGNED','REMINDER','CHECKED_IN'))
 or (kind='REASSIGNED' and t.id=previous_staff)
 or (t.reception and t.user_id=v.actor and v.source in ('OFFLINE','WALK_IN') and kind='CONFIRMED'))
 ) r join users u on u.id=r.uid and u.account_status='ACTIVE'
 where v.id=appointment order by r.uid,r.priority
 on conflict do nothing;
end $$;

create function emit_booking_events() returns trigger language plpgsql as $$
declare occurrence_id text:=nextval('booking_occurrences')::text;
begin
 if tg_table_name='visit_attempts' then
  if new.status='FAILED' and exists(select from gg_visits where id=new.visit and state='PAY' and payment is null and deadline>now()) then
   perform booking_event(new.visit,'PAYMENT_FAILED',new.payment);
  end if;
 elsif tg_table_name='visit_refunds' then
  if new.status in ('PROCESSED','FAILED') then perform booking_event(new.visit,'REFUND_'||new.status,new.payment);end if;
 else
  if tg_op='UPDATE' and ((old.starts,old.staff) is distinct from (new.starts,new.staff) or new.state in ('CANCELLED','NO_SHOW','DONE','CHECKED_IN','EXPIRED')) then
   update booking_inbox set obsolete=true where visit=new.id and event='REMINDER' and not obsolete;
  end if;
  if tg_op='INSERT' or new.state<>old.state then
   if new.state='PAY' then
    if old.state='REQUESTED' then perform booking_event(new.id,'APPROVED',occurrence_id);end if;
    perform booking_event(new.id,'PAYMENT_REQUIRED',occurrence_id);
   else perform booking_event(new.id,new.state,occurrence_id); end if;
  end if;
  if tg_op='UPDATE' then
   if old.starts<>new.starts then perform booking_event(new.id,'RESCHEDULED',occurrence_id);end if;
   if old.proposed is distinct from new.proposed and new.proposed is not null then perform booking_event(new.id,'PROPOSED',occurrence_id);end if;
   if old.staff<>new.staff then perform booking_event(new.id,'REASSIGNED',occurrence_id,old.staff);end if;
  end if;
 end if;
 return new;
end $$;
create trigger inbox_visit after insert or update on gg_visits for each row execute function emit_booking_events();
create trigger inbox_payment after insert or update on visit_attempts for each row execute function emit_booking_events();
create trigger inbox_refund after insert or update on visit_refunds for each row execute function emit_booking_events();
