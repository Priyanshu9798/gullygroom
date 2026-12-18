alter table shop_staff add column reception boolean not null default false;
-- Reassigning an identity or ending active employment revokes delegated access.
create function reset_reception() returns trigger language plpgsql as $$
begin
 if new.user_id is distinct from old.user_id or new.status <> 'ACTIVE' then new.reception=false; end if;
 return new;
end $$;
create trigger revoke_reception before update on shop_staff for each row execute function reset_reception();
