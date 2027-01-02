create table user_addresses (
 id bigint generated always as identity primary key,
 user_id bigint not null references users(id),
 label varchar(40) not null,
 address_line_1 varchar(200) not null,
 address_line_2 varchar(200),
 locality varchar(100) not null,
 city varchar(100) not null,
 state varchar(100) not null,
 postal_code varchar(12) not null,
 latitude numeric(9,6), longitude numeric(9,6),
 is_default boolean not null default false,
 created_at timestamptz not null default clock_timestamp(),
 updated_at timestamptz not null default clock_timestamp(),
 check(latitude is null or latitude between -90 and 90),
 check(longitude is null or longitude between -180 and 180),
 check((latitude is null)=(longitude is null))
);
create unique index user_addresses_one_default on user_addresses(user_id) where is_default;
create index user_addresses_owner_page on user_addresses(user_id,id);

alter table user_profiles add column grooming_preferences jsonb not null default '{}'::jsonb;
alter table user_profiles add constraint user_profiles_grooming_preferences_object
 check(jsonb_typeof(grooming_preferences)='object' and octet_length(grooming_preferences::text)<=4000);

create table booking_waitlist (
 id uuid primary key,
 customer bigint not null references users(id),
 shop bigint not null references shops(id),
 service bigint not null references shop_services(id),
 staff bigint references shop_staff(id),
 starts_after timestamptz not null,
 ends_before timestamptz not null,
 status text not null check(status in ('ACTIVE','NOTIFIED','BOOKED','CANCELLED','EXPIRED')),
 client_request_id uuid not null,
 created_at timestamptz not null default clock_timestamp(),
 updated_at timestamptz not null default clock_timestamp(),
 check(starts_after<ends_before),
 unique(customer,client_request_id)
);
create index booking_waitlist_match on booking_waitlist(shop,service,starts_after,ends_before) where status='ACTIVE';
create index booking_waitlist_customer on booking_waitlist(customer,created_at desc);

create table shop_reports (
 id uuid primary key,
 reporter bigint not null references users(id),
 shop bigint not null references shops(id),
 category text not null check(category in ('SAFETY','MISLEADING_INFO','SERVICE_QUALITY','FRAUD','OTHER')),
 description varchar(3000) not null,
 status text not null default 'OPEN' check(status in ('OPEN','IN_REVIEW','RESOLVED','DISMISSED')),
 created_at timestamptz not null default clock_timestamp(),
 updated_at timestamptz not null default clock_timestamp()
);
create index shop_reports_admin_page on shop_reports(status,created_at desc);

create table shop_appeals (
 id uuid primary key,
 shop bigint not null references shops(id),
 owner bigint not null references users(id),
 subject varchar(120) not null,
 explanation varchar(5000) not null,
 status text not null default 'OPEN' check(status in ('OPEN','IN_REVIEW','ACCEPTED','REJECTED')),
 created_at timestamptz not null default clock_timestamp(),
 updated_at timestamptz not null default clock_timestamp()
);
create index shop_appeals_admin_page on shop_appeals(status,created_at desc);

create table shop_case_events (
 id bigint generated always as identity primary key,
 case_kind text not null check(case_kind in ('REPORT','APPEAL')),
 case_id uuid not null,
 actor bigint references users(id),
 action text not null check(action in ('SUBMITTED','STATUS_CHANGED')),
 status text not null,
 created_at timestamptz not null default clock_timestamp()
);
create index shop_case_events_page on shop_case_events(case_kind,case_id,id);
