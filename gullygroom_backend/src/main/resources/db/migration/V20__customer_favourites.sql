create table customer_favourites (
    id bigint generated always as identity primary key,
    customer bigint not null references users on delete cascade,
    shop bigint not null references shops,
    staff bigint,
    foreign key(shop,staff) references shop_staff(shop_id,id),
    created timestamptz not null default clock_timestamp(),
    unique nulls not distinct(customer,shop,staff)
);
create index favourites_page on customer_favourites(customer,id desc);
