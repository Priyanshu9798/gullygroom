-- Run after V4, before V5, on a disposable copy first.
-- Both queries must return no rows. No data is changed.
BEGIN READ ONLY;

-- The partial unique index in V5 applies to every non-archived linked profile.
select user_id, array_agg(id order by id) as staff_ids, array_agg(shop_id order by id) as shop_ids
from shop_staff
where user_id is not null and status <> 'ARCHIVED'
group by user_id
having count(*) > 1
order by user_id;

-- Active records must represent staff accounts or an owner working in their own salon.
select t.id as staff_id,t.shop_id,t.user_id,u.role
from shop_staff t join shops s on s.id=t.shop_id
left join users u on u.id=t.user_id
where t.status <> 'ARCHIVED'
  and (t.user_id is null or (u.role <> 'STAFF' and not (u.role='OWNER' and s.owner_user_id=t.user_id)))
order by t.shop_id,t.id;

COMMIT;
