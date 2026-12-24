create table offer_campaigns (
    id bigserial primary key,
    code varchar(24) not null unique,
    name varchar(120) not null,
    benefit text not null check(benefit in ('CUSTOMER_FEE_WAIVER','COMMISSION_WAIVER')),
    budget_paise bigint not null check(budget_paise>0),
    reserved_paise bigint not null default 0 check(reserved_paise>=0),
    spent_paise bigint not null default 0 check(spent_paise>=0),
    starts_at timestamptz not null,
    ends_at timestamptz not null,
    max_redemptions integer not null check(max_redemptions>0),
    status text not null check(status in ('DRAFT','ACTIVE','PAUSED','CLOSED')),
    created_by bigint not null references users(id),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    check(ends_at>starts_at),
    check(reserved_paise+spent_paise<=budget_paise)
);
create table offer_redemptions (
    id bigserial primary key,
    campaign bigint not null references offer_campaigns(id),
    customer bigint not null references users(id),
    visit uuid not null unique references gg_visits(id),
    savings_paise bigint not null check(savings_paise>0),
    status text not null check(status in ('RESERVED','CONSUMED','RELEASED')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);
create unique index offer_redemptions_one_live_use on offer_redemptions(campaign,customer) where status in ('RESERVED','CONSUMED');
alter table gg_visits add column offer_campaign_id bigint references offer_campaigns(id);
alter table gg_visits add column offer_savings_paise bigint not null default 0 check(offer_savings_paise>=0);
