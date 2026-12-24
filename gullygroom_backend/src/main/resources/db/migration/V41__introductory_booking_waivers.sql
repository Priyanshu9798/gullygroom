alter table shops add column introduction_started_at timestamptz;
update shops set introduction_started_at=created_at where status='ACTIVE';

create function start_salon_introduction() returns trigger language plpgsql as $$
begin
    if new.status='ACTIVE' and new.introduction_started_at is null then
        new.introduction_started_at=clock_timestamp();
    end if;
    return new;
end $$;
create trigger shops_start_introduction before insert or update of status on shops
for each row execute function start_salon_introduction();

alter table gg_visits add column pricing_customer_fee_waived boolean not null default false;
alter table gg_visits add column pricing_salon_commission_waived boolean not null default false;
