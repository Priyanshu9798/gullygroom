create table pricing_policies (
    id bigserial primary key,
    shop_id bigint references shops(id),
    revision bigint not null default 1 check (revision > 0),
    model varchar(32) not null check (model in ('CUSTOMER_PLUS_COMMISSION','COMBINED_MINIMUM')),
    payment_mode varchar(16) not null check (payment_mode in ('SPLIT','FULL_ONLINE')),
    customer_fee_paise bigint not null check (customer_fee_paise between 0 and 100000000),
    commission_minimum_paise bigint not null check (commission_minimum_paise between 0 and 100000000),
    commission_rate_bps integer not null check (commission_rate_bps between 0 and 10000),
    combined_minimum_paise bigint not null check (combined_minimum_paise between 0 and 100000000),
    customer_allocation_bps integer not null check (customer_allocation_bps between 0 and 10000),
    minimum_service_paise bigint not null check (minimum_service_paise between 0 and 2000000000),
    updated_by bigint references users(id),
    updated_at timestamptz not null default clock_timestamp()
);

create unique index pricing_policy_global on pricing_policies ((shop_id is null)) where shop_id is null;
create unique index pricing_policy_shop on pricing_policies(shop_id) where shop_id is not null;

insert into pricing_policies(shop_id,model,payment_mode,customer_fee_paise,commission_minimum_paise,
    commission_rate_bps,combined_minimum_paise,customer_allocation_bps,minimum_service_paise)
values(null,'CUSTOMER_PLUS_COMMISSION','SPLIT',300,300,400,600,5000,0);

create table pricing_policy_history (
    seq bigserial primary key,
    policy_id bigint not null,
    shop_id bigint,
    revision bigint not null,
    actor bigint references users(id),
    reason varchar(300) not null,
    policy jsonb not null,
    system_event boolean not null default false,
    recorded_at timestamptz not null default clock_timestamp(),
    check ((system_event and actor is null) or (not system_event and actor is not null))
);

create function protect_pricing_policy_history() returns trigger language plpgsql as $$
begin
    raise exception 'Pricing policy history is append-only' using errcode='23514';
end $$;

create trigger pricing_history_no_update before update or delete on pricing_policy_history
    for each row execute function protect_pricing_policy_history();

insert into pricing_policy_history(policy_id,shop_id,revision,reason,policy,system_event)
select id,shop_id,revision,'Initial Phase 07 pricing policy',
    jsonb_build_object('model',model,'paymentMode',payment_mode,'customerFeePaise',customer_fee_paise,
      'commissionMinimumPaise',commission_minimum_paise,'commissionRateBps',commission_rate_bps,
      'combinedMinimumPaise',combined_minimum_paise,'customerAllocationBps',customer_allocation_bps,
      'minimumServicePaise',minimum_service_paise),true
from pricing_policies where shop_id is null;

alter table gg_visits
    add column pricing_policy_id bigint,
    add column pricing_policy_revision bigint not null default 0,
    add column pricing_model varchar(32) not null default 'LEGACY_ADVANCE',
    add column payment_mode varchar(16) not null default 'LEGACY_ADVANCE',
    add column service_amount_paise bigint not null default 0,
    add column customer_fee_paise bigint not null default 0,
    add column commission_paise bigint not null default 0,
    add column platform_revenue_paise bigint not null default 0,
    add column platform_charge_paise bigint not null default 0,
    add column customer_total_paise bigint not null default 0,
    add column salon_amount_paise bigint not null default 0,
    add column pricing_customer_allocation_bps integer not null default 0,
    add column pricing_commission_rate_bps integer not null default 0,
    add column pricing_commission_minimum_paise bigint not null default 0,
    add column pricing_combined_minimum_paise bigint not null default 0,
    add column pricing_minimum_service_paise bigint not null default 0,
    add column pricing_locked boolean not null default true;

update gg_visits set
    service_amount_paise=(price*100)::bigint,
    platform_charge_paise=token,
    customer_total_paise=(price*100)::bigint,
    salon_amount_paise=greatest((price*100)::bigint-token,0);

do $$
declare c record;
begin
    for c in select conname from pg_constraint
      where conrelid='gg_visits'::regclass and contype='c'
        and lower(pg_get_constraintdef(oid)) ~ 'token.*1000000'
    loop
      execute format('alter table gg_visits drop constraint %I',c.conname);
    end loop;
end $$;

alter table gg_visits
    add constraint visit_token_paise_range check (token between 0 and 2147483647),
    add constraint visit_pricing_amounts_nonnegative check (
        service_amount_paise >= 0 and customer_fee_paise >= 0 and commission_paise >= 0 and
        platform_revenue_paise >= 0 and platform_charge_paise >= 0 and customer_total_paise >= 0 and
        salon_amount_paise >= 0 and commission_paise <= service_amount_paise
    ),
    add constraint visit_pricing_conservation check (
        payment_mode='LEGACY_ADVANCE' or
        customer_total_paise = service_amount_paise + customer_fee_paise and
        platform_revenue_paise = customer_fee_paise + commission_paise and
        salon_amount_paise = service_amount_paise - commission_paise
    ),
    add constraint visit_pricing_mode check (payment_mode in ('LEGACY_ADVANCE','WALK_IN','SPLIT','FULL_ONLINE')),
    add constraint visit_pricing_model check (pricing_model in ('LEGACY_ADVANCE','CUSTOMER_PLUS_COMMISSION','COMBINED_MINIMUM')),
    add constraint visit_platform_charge check (
        not pricing_locked or
        payment_mode='LEGACY_ADVANCE' or
        (payment_mode='SPLIT' and platform_charge_paise=platform_revenue_paise) or
        (payment_mode='FULL_ONLINE' and platform_charge_paise=customer_total_paise) or
        (payment_mode='WALK_IN' and platform_charge_paise=0) or
        (payment_mode='LEGACY_ADVANCE')
    );

update gg_visits set token=platform_charge_paise where source='ONLINE';

create function protect_visit_pricing_snapshot() returns trigger language plpgsql as $$
begin
    if old.pricing_locked and (
        not new.pricing_locked or
        old.pricing_policy_id,old.pricing_policy_revision,old.pricing_model,old.payment_mode,
        old.service_amount_paise,old.customer_fee_paise,old.commission_paise,old.platform_revenue_paise,
        old.platform_charge_paise,old.customer_total_paise,old.salon_amount_paise,
        old.pricing_customer_allocation_bps,old.pricing_commission_rate_bps,
        old.pricing_commission_minimum_paise,old.pricing_combined_minimum_paise,
        old.pricing_minimum_service_paise,old.price,old.token
    ) is distinct from (
        new.pricing_policy_id,new.pricing_policy_revision,new.pricing_model,new.payment_mode,
        new.service_amount_paise,new.customer_fee_paise,new.commission_paise,new.platform_revenue_paise,
        new.platform_charge_paise,new.customer_total_paise,new.salon_amount_paise,
        new.pricing_customer_allocation_bps,new.pricing_commission_rate_bps,
        new.pricing_commission_minimum_paise,new.pricing_combined_minimum_paise,
        new.pricing_minimum_service_paise,new.price,new.token
    ) then
        raise exception 'Booking pricing snapshot is immutable' using errcode='23514';
    end if;
    return new;
end $$;

create trigger visit_pricing_snapshot_immutable before update on gg_visits
    for each row execute function protect_visit_pricing_snapshot();
