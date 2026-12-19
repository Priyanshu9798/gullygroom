-- A per-user revision allows cheap polling even for operational changes without a bell event.
create table booking_revision(recipient bigint primary key references users, revision bigint not null);
create function touch_booking_revision() returns trigger language plpgsql as $$
declare target uuid;
begin
 if tg_table_name='gg_visits' then target=new.id; else target=new.visit; end if;
 insert into booking_revision(recipient,revision)
 select distinct r.uid,1 from gg_visits v join shops s on s.id=v.shop
 join shop_staff t on t.id=v.staff left join gg_visits g on g.id=v.group_id
 cross join lateral (values(s.owner_user_id),(coalesce(v.customer,g.customer)),(t.user_id)) r(uid)
 where v.id=target and r.uid is not null order by r.uid
 on conflict(recipient) do update set revision=booking_revision.revision+1;
 return new;
end $$;
create trigger touch_visit after insert or update on gg_visits for each row execute function touch_booking_revision();
create trigger touch_payment after insert or update on visit_attempts for each row execute function touch_booking_revision();
create trigger touch_refund after insert or update on visit_refunds for each row execute function touch_booking_revision();
create index visit_reminder_scan on gg_visits(starts) where state='CONFIRMED';
