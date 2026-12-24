create table salon_route_accounts (
    shop bigint primary key references shops(id),
    provider_account_id text not null unique check (provider_account_id ~ '^acc_[A-Za-z0-9]{10,30}$'),
    verified boolean not null default false,
    updated_at timestamptz not null default now(),
    updated_by bigint not null references users(id)
);
