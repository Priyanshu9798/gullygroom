create or replace function queue_promotional_publication() returns trigger language plpgsql as $$
begin
 if tg_op='INSERT' then
   if new.status<>'ACTIVE' then return new; end if;
 elsif old.status='ACTIVE' or new.status<>'ACTIVE' then
   return new;
 end if;
 if tg_table_name='salon_offers' and (to_jsonb(new)->>'approved_by') is not null then
   insert into promotional_campaigns(kind,offer_id,audience_max_id)
     values('SALON',new.id,coalesce((select max(id) from users),0)) on conflict do nothing;
 elsif tg_table_name='offer_campaigns' and (to_jsonb(new)->>'benefit')='CUSTOMER_FEE_WAIVER' then
   insert into promotional_campaigns(kind,offer_id,audience_max_id)
     values('PLATFORM',new.id,coalesce((select max(id) from users),0)) on conflict do nothing;
 end if;
 return new;
end $$;
