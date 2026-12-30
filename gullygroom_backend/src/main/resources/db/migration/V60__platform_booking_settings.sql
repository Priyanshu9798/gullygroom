create table platform_booking_settings (
    id smallint primary key default 1 check (id = 1),
    revision bigint not null check (revision > 0),
    payment_minutes smallint not null check (payment_minutes between 1 and 60),
    approval_minutes smallint not null check (approval_minutes between 1 and 60),
    updated_by bigint references users(id),
    updated_at timestamptz not null default clock_timestamp()
);

insert into platform_booking_settings(id,revision,payment_minutes,approval_minutes)
values (1,1,10,10);

create table platform_booking_settings_history (
    id bigint generated always as identity primary key,
    revision bigint not null,
    actor bigint not null references users(id),
    reason varchar(300) not null,
    payment_minutes smallint not null,
    approval_minutes smallint not null,
    created_at timestamptz not null default clock_timestamp()
);

create index idx_platform_booking_settings_history_revision
    on platform_booking_settings_history(revision desc);
