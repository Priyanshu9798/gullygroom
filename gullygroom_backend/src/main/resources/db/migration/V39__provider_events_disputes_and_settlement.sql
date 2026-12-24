alter table visit_webhooks add column event_id text;
create unique index visit_webhooks_event_id_uq on visit_webhooks(event_id) where event_id is not null;

create table payment_disputes (
    provider_id text primary key,
    payment text not null references visit_attempts(payment),
    visit uuid not null references gg_visits(id),
    amount_paise bigint not null check(amount_paise > 0),
    currency text not null,
    status text not null check(status in ('OPEN','UNDER_REVIEW','ACTION_REQUIRED','WON','LOST','CLOSED')),
    respond_by timestamptz,
    created timestamptz not null default now(),
    updated timestamptz not null default now()
);
create index payment_disputes_open_visit_idx on payment_disputes(visit) where status in ('OPEN','UNDER_REVIEW','ACTION_REQUIRED');

create table payment_dispute_events (
    id bigserial primary key,
    provider_id text not null references payment_disputes(provider_id),
    event_id text not null unique,
    status text not null,
    recorded timestamptz not null default now()
);

create table settlement_policy (
    singleton boolean primary key default true check(singleton),
    route_eligible boolean not null default false,
    payouts_enabled boolean not null default false,
    updated timestamptz not null default now(),
    updated_by bigint references users(id)
);
insert into settlement_policy(singleton) values(true);

create table settlement_items (
    visit uuid primary key references gg_visits(id),
    payment text not null unique references visit_attempts(payment),
    amount_paise bigint not null check(amount_paise > 0),
    idempotency_key text not null unique,
    status text not null check(status in ('ELIGIBLE','BLOCKED','QUEUED','PROCESSING','SETTLED','FAILED','REVERSED')),
    transfer_id text unique,
    failure_code text,
    created timestamptz not null default now(),
    updated timestamptz not null default now()
);

create table settlement_events (
    id bigserial primary key,
    visit uuid not null references settlement_items(visit),
    event_id text not null unique,
    event_type text not null,
    transfer_id text,
    detail text,
    recorded timestamptz not null default now()
);
