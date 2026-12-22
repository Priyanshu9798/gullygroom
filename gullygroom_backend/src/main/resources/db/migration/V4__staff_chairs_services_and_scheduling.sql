create extension if not exists btree_gist;

create table shop_staff (
 id bigint generated always as identity primary key, shop_id bigint not null references shops(id), unique(shop_id,id),
 user_id bigint references users(id), display_name varchar(100) not null check(trim(display_name)<>''),
 title varchar(100), bio varchar(800), experience int check(experience between 0 and 90),
 level varchar(12) check(level in ('TRAINEE','JUNIOR','SENIOR')), specialization varchar(160),
 bookable boolean not null default false, status varchar(16) not null default 'ACTIVE'
 check(status in ('ACTIVE','INACTIVE','SUSPENDED','ARCHIVED')),
 archived_at timestamptz, version bigint not null default 0, created_at timestamptz not null default now(), updated_at timestamptz not null default now()
);
create unique index current_staff_user on shop_staff(shop_id,user_id) where status <> 'ARCHIVED';
create unique index current_staff_name on shop_staff(shop_id,lower(trim(display_name))) where status <> 'ARCHIVED';
create index staff_identity on shop_staff(user_id);

alter table staff_invitations
 add column membership boolean not null default false,
 add column updated_at timestamptz not null default now(),
 add column revoked_at timestamptz,
 add column version bigint not null default 0,
 add constraint membership_shop check(not membership or shop_id is not null),
 add constraint invitation_shop foreign key(shop_id) references shops(id) not valid,
 drop constraint chk_si_status;
alter table staff_invitations add constraint chk_si_status
 check(status in ('PENDING','ACCEPTED','DECLINED','REVOKED','EXPIRED'));
create unique index pending_invite on staff_invitations(shop_id,lower(email)) where membership and status='PENDING';
create table invitation_limits (
 user_id bigint primary key references users(id), window_start timestamptz not null, attempts int not null
);

create table shop_chairs (
 id bigint generated always as identity primary key, shop_id bigint not null references shops(id), unique(shop_id,id), number int not null check(number between 1 and 4), name varchar(80) not null, description varchar(500),
 preferred_staff_id bigint, foreign key(shop_id,preferred_staff_id) references shop_staff(shop_id,id),
 status varchar(16) not null check(status in ('ACTIVE','INACTIVE','MAINTENANCE','ARCHIVED')),
 archived_at timestamptz, version bigint not null default 0, created_at timestamptz not null default now(), updated_at timestamptz not null default now()
);
create unique index current_chair on shop_chairs(shop_id,number) where status <> 'ARCHIVED';

create table shop_services (
 id bigint generated always as identity primary key, shop_id bigint not null references shops(id), unique(shop_id,id), name varchar(100) not null check(trim(name)<>''), description varchar(800),
 category varchar(10) not null check(category in ('HAIR','BEARD','FACE','KIDS','OTHER')),
 price numeric(12,2) not null check(price>=0), duration int not null check(duration between 5 and 240),
 buffer int not null check(buffer in (0,5,10)), featured boolean not null default false,
 display_order int not null default 0, image bytea check(octet_length(image)<=1048576),
 status varchar(16) not null check(status in ('ACTIVE','INACTIVE','ARCHIVED')), archived_at timestamptz, version bigint not null default 0, created_at timestamptz not null default now(), updated_at timestamptz not null default now()
);
create unique index current_service on shop_services(shop_id,lower(regexp_replace(trim(name),'[[:space:]]+',' ','g'))) where status <> 'ARCHIVED';
create table staff_services (
 shop_id bigint not null, staff_id bigint not null, service_id bigint not null,
 primary key(shop_id,staff_id,service_id),
 foreign key(shop_id,staff_id) references shop_staff(shop_id,id),
 foreign key(shop_id,service_id) references shop_services(shop_id,id),
 custom_price numeric(12,2) check(custom_price>=0), custom_duration int check(custom_duration between 5 and 240),
 active boolean not null, version bigint not null default 0, created_at timestamptz not null default now(), updated_at timestamptz not null default now()
);

-- A dated OFF row explicitly replaces recurring shifts. Breaks share the shift's day key.
create table staff_windows (
 id bigint generated always as identity primary key, shop_id bigint not null references shops(id), unique(shop_id,id), staff_id bigint not null, foreign key(shop_id,staff_id) references shop_staff(shop_id,id),
 weekday int not null check(weekday between 1 and 7), work_date date,
 check(work_date is null or extract(isodow from work_date)=weekday),
 kind varchar(10) not null check(kind in ('SHIFT','BREAK','OFF')), label varchar(80),
 starts time not null, ends time not null, check(starts<ends), version bigint not null default 0, created_at timestamptz not null default now(), updated_at timestamptz not null default now(),
 exclude using gist(staff_id with =, weekday with =, (coalesce(work_date,date '-infinity')) with =,
 kind with =, tsrange(date '2000-01-01'+starts,date '2000-01-01'+ends,'[)') with &&)
);
create index staff_calendar on staff_windows(shop_id,staff_id,weekday,work_date);
create table staff_leaves (
 id bigint generated always as identity primary key, shop_id bigint not null references shops(id), unique(shop_id,id), staff_id bigint not null, foreign key(shop_id,staff_id) references shop_staff(shop_id,id),
 starts timestamptz not null, ends timestamptz not null, check(starts<ends),
 reason varchar(500) not null, status varchar(12) not null check(status in ('PENDING','APPROVED','REJECTED','CANCELLED')),
 reviewed_by bigint references users(id), reviewed_at timestamptz, comment varchar(500), version bigint not null default 0, created_at timestamptz not null default now(), updated_at timestamptz not null default now(),
 exclude using gist(staff_id with =,tstzrange(starts,ends,'[)') with &&) where(status='APPROVED')
);
create index staff_absence on staff_leaves(shop_id,staff_id,starts);
create table chair_unavailability (
 id bigint generated always as identity primary key, shop_id bigint not null references shops(id), unique(shop_id,id), chair_id bigint not null, foreign key(shop_id,chair_id) references shop_chairs(shop_id,id),
 starts timestamptz not null, ends timestamptz not null, check(starts<ends), reason varchar(500) not null,
 created_by bigint not null references users(id), cancelled_at timestamptz, version bigint not null default 0, created_at timestamptz not null default now(), updated_at timestamptz not null default now(),
 exclude using gist(chair_id with =,tstzrange(starts,ends,'[)') with &&) where(cancelled_at is null)
);
create index chair_calendar on chair_unavailability(shop_id,chair_id,starts);
