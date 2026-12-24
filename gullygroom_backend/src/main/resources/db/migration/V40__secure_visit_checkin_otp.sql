create table visit_checkin_otps (
    visit uuid primary key references gg_visits(id),
    code_hmac text not null,
    expires timestamptz not null,
    attempts integer not null default 0 check(attempts between 0 and 6),
    consumed_at timestamptz,
    created timestamptz not null default now()
);
