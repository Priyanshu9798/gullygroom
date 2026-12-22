alter table shops add column instant_booking boolean not null default false;
create table gg_visits (
 id uuid primary key, customer bigint not null references users(id),
 shop bigint not null references shops(id), staff bigint not null, chair bigint not null, service bigint not null,
 foreign key(shop,staff) references shop_staff(shop_id,id),
 foreign key(shop,chair) references shop_chairs(shop_id,id),
 foreign key(shop,service) references shop_services(shop_id,id),
 starts timestamptz not null, finishes timestamptz not null, released timestamptz not null,
 check(starts<finishes and finishes<=released),
 price numeric(12,2) not null check(price>=1),
 token integer not null check(token between 100 and 1000 and token<=price*100),
 notes varchar(300) not null,
 state text not null check(state in ('REQUESTED','PAY','CONFIRMED','DECLINED','CANCELLED','EXPIRED','DONE')),
 deadline timestamptz not null, gateway_order text unique, payment text unique,
 check(state not in ('CONFIRMED','DONE') or payment is not null),
 exclude using gist(staff with =,tstzrange(starts,released,'[)') with &&)
 where(state in ('REQUESTED','PAY','CONFIRMED','DONE')),
 exclude using gist(chair with =,tstzrange(starts,released,'[)') with &&)
 where(state in ('REQUESTED','PAY','CONFIRMED','DONE')),
 exclude using gist(customer with =,tstzrange(starts,finishes,'[)') with &&)
 where(state in ('REQUESTED','PAY','CONFIRMED','DONE'))
);
create index visits_owner on gg_visits(shop,starts);
create index visits_customer on gg_visits(customer,starts);
create unique index visits_pending on gg_visits(customer) where state in ('REQUESTED','PAY');
