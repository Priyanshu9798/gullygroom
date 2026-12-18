create function protect_reserved_resource() returns trigger language plpgsql as $$
declare worker bigint; seat bigint;
begin
 if tg_table_name='staff_leaves' then
  if new.status<>'APPROVED' then return new; end if;
  worker=new.staff_id;
 else
  if new.cancelled_at is not null then return new; end if;
  seat=new.chair_id;
 end if;
 if exists(select 1 from gg_visits where shop=new.shop_id and (staff=worker or chair=seat)
  and starts<new.ends and released>new.starts and (state in ('CONFIRMED','CHECKED_IN','IN_PROGRESS')
  or (state in ('REQUESTED','PAY') and deadline>clock_timestamp()))) then
  raise exception 'Resolve overlapping visits first' using errcode='23514';
 end if;
 return new;
end $$;
create trigger protect_staff before insert or update on staff_leaves for each row execute function protect_reserved_resource();
create trigger protect_chair before insert or update on chair_unavailability for each row execute function protect_reserved_resource();
create index visit_customer_pending_history on visit_history(recorded,visit) where prior is null;
