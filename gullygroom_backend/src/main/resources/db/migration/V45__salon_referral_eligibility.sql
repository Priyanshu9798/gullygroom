create table salon_referral_codes (
    shop bigint primary key references shops(id),
    code varchar(24) not null unique,
    created_at timestamptz not null default now()
);
create table salon_referrals (
    id bigserial primary key,
    code varchar(24) not null references salon_referral_codes(code),
    referrer_shop bigint not null references shops(id),
    referred_shop bigint not null unique references shops(id),
    genuine_completed_bookings integer not null default 0 check(genuine_completed_bookings>=0),
    status text not null check(status in ('REGISTERED','ELIGIBLE','REWARD_POLICY_REQUIRED','REWARD_ELIGIBLE')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    check(referrer_shop<>referred_shop)
);
create index salon_referrals_referrer_idx on salon_referrals(referrer_shop,created_at desc);
create table salon_referral_policy (
    singleton boolean primary key default true check(singleton),
    reward_paise bigint check(reward_paise is null or reward_paise>0),
    updated_by bigint references users(id),
    updated_at timestamptz not null default now()
);
insert into salon_referral_policy(singleton) values(true);
