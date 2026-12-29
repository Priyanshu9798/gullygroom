-- Preserve the V14 event contract while filtering future recipients by current role.
-- Existing inbox history remains stored; Java read and delivery paths recheck authority.
create or replace function booking_event(appointment uuid,kind text,version_key text,previous_staff bigint default null)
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
 s.name||' '||chr(183)||' '||to_char(coalesce(case when kind='PROPOSED' then v.proposed end,v.starts)
 at time zone 'Asia/Kolkata','DD Mon YYYY HH24:MI')||' IST',
 jsonb_build_object('starts',v.starts,'state',v.state,'proposed',v.proposed)
 from gg_visits v join shops s on s.id=v.shop
 left join gg_visits parent on parent.id=v.group_id
 cross join lateral (
   select coalesce(v.customer,parent.customer) uid,'CUSTOMER' audience,1 priority
   where kind not in ('CHECKED_IN','REFUND_FAILED')
   union all
   select s.owner_user_id,'OWNER',2
   where kind in ('REQUESTED','CONFIRMED','CANCELLED','RESCHEDULED','REASSIGNED',
       'REMINDER','CHECKED_IN','REFUND_PROCESSED','REFUND_FAILED','EXPIRED')
   union all
   select t.user_id,
       case when t.id=v.staff then 'STAFF' when t.id=previous_staff then 'PREVIOUS'
           else 'RECEPTION' end,3
   from shop_staff t where t.shop_id=v.shop and t.status='ACTIVE' and (
       (t.id=v.staff and kind in ('CONFIRMED','CANCELLED','RESCHEDULED','REASSIGNED',
           'REMINDER','CHECKED_IN'))
       or (kind='REASSIGNED' and t.id=previous_staff)
       or (t.reception and t.user_id=v.actor and v.source in ('OFFLINE','WALK_IN')
           and kind='CONFIRMED'))
 ) r join users u on u.id=r.uid and u.account_status='ACTIVE'
 where v.id=appointment and (
   (r.audience='CUSTOMER' and u.role='CUSTOMER') or
   (r.audience='OWNER' and u.role='OWNER' and s.owner_user_id=r.uid) or
   (r.audience in ('STAFF','PREVIOUS','RECEPTION') and u.role in ('STAFF','OWNER'))
 )
 order by r.uid,r.priority
 on conflict do nothing;
end $$;
