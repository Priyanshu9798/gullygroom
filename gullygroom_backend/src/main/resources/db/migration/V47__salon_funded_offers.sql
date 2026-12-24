create table salon_offers (
    id bigserial primary key,
    shop bigint not null references shops(id),
    code varchar(24) not null,
    name varchar(120) not null,
    kind text not null check (kind in ('PERCENT','FIXED','COMBO','FIRST_VISIT','DAY_SPECIFIC','OFF_PEAK')),
    discount_bps integer not null default 0 check (discount_bps between 0 and 10000),
    discount_paise bigint not null default 0 check (discount_paise >= 0),
    required_services bigint[] not null default '{}',
    weekday integer check (weekday between 1 and 7),
    local_start_minute integer check (local_start_minute between 0 and 1439),
    local_end_minute integer check (local_end_minute between 1 and 1440),
    minimum_service_paise bigint not null default 0 check (minimum_service_paise >= 0),
    budget_paise bigint not null check (budget_paise > 0),
    reserved_paise bigint not null default 0 check (reserved_paise >= 0),
    spent_paise bigint not null default 0 check (spent_paise >= 0),
    max_redemptions integer not null check (max_redemptions > 0),
    starts_at timestamptz not null,
    ends_at timestamptz not null,
    status text not null default 'DRAFT' check (status in ('DRAFT','ACTIVE','PAUSED','CLOSED')),
    created_by bigint not null references users(id),
    approved_by bigint references users(id),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    unique(shop,code),
    check (ends_at > starts_at),
    check ((discount_bps > 0 and discount_paise = 0) or (discount_bps = 0 and discount_paise > 0)),
    check (reserved_paise + spent_paise <= budget_paise),
    check (kind <> 'COMBO' or cardinality(required_services) >= 2),
    check (kind <> 'DAY_SPECIFIC' or weekday is not null),
    check (kind <> 'OFF_PEAK' or (local_start_minute is not null and local_end_minute is not null and local_end_minute > local_start_minute))
);
create table salon_offer_redemptions (
    id bigserial primary key,
    offer bigint not null references salon_offers(id),
    customer bigint not null references users(id),
    visit uuid not null unique references gg_visits(id),
    savings_paise bigint not null check (savings_paise > 0),
    status text not null check (status in ('RESERVED','CONSUMED','RELEASED')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);
create unique index salon_offer_one_live_use on salon_offer_redemptions(offer,customer) where status in ('RESERVED','CONSUMED');
alter table gg_visits add column salon_offer_id bigint references salon_offers(id);
alter table gg_visits add column salon_offer_savings_paise bigint not null default 0 check (salon_offer_savings_paise >= 0);
