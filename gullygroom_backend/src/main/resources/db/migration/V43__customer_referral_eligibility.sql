create table customer_referral_codes (
    customer bigint primary key references users(id),
    code varchar(24) not null unique,
    created_at timestamptz not null default now()
);
create table customer_referrals (
    id bigserial primary key,
    code varchar(24) not null references customer_referral_codes(code),
    referrer bigint not null references users(id),
    invitee bigint not null unique references users(id),
    status text not null check(status in ('REGISTERED','WAITING_DISPUTE_WINDOW','REWARD_POLICY_REQUIRED','DISPUTED','REWARD_ELIGIBLE')),
    first_completed_visit uuid references gg_visits(id),
    completed_at timestamptz,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    check(referrer<>invitee)
);
create index customer_referrals_referrer_idx on customer_referrals(referrer,created_at desc);
create table customer_referral_policy (
    singleton boolean primary key default true check(singleton),
    reward_paise bigint check(reward_paise is null or reward_paise>0),
    dispute_window_days integer check(dispute_window_days is null or dispute_window_days between 1 and 365),
    updated_by bigint references users(id),
    updated_at timestamptz not null default now()
);
insert into customer_referral_policy(singleton) values(true);
