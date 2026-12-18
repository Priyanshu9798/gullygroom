-- Stop on conflicting legacy rows. Never pick an employer for a user.
alter table staff_invitations add column invited_name varchar(100);
create unique index one_current_workplace on shop_staff(user_id)
 where user_id is not null and status <> 'ARCHIVED';

-- Require explicit reconciliation for legacy offline and customer profiles.
do $$
begin
  if exists (
    select 1 from shop_staff t join shops s on s.id=t.shop_id
    left join users u on u.id=t.user_id where t.status <> 'ARCHIVED'
    and (t.user_id is null or (u.role <> 'STAFF' and not
      (u.role='OWNER' and s.owner_user_id=t.user_id)))
  ) then
    raise exception 'Resolve legacy staff identities before V5. See preflight.sql';
  end if;
end $$;
