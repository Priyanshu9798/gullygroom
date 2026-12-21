-- Only future, independently attributable online root completions are candidates.
create table review_receipts (
    visit uuid primary key,
    shop bigint not null,
    foreign key (shop,visit) references gg_visits(shop,id),
    recipient bigint not null references users,
    performer bigint not null references users,
    check (recipient <> performer),
    completed timestamptz not null,
    received timestamptz,
    performed timestamptz,
    restricted boolean not null default false
);
create index receipt_barber on review_receipts(performer,completed desc);
create index receipt_shop on review_receipts(shop,completed desc);
create function capture_review_candidate() returns trigger language plpgsql as $$
begin
    insert into review_receipts(visit,shop,recipient,performer,completed)
    select v.id,v.shop,v.customer,t.user_id,new.recorded
    from gg_visits v join shop_staff t on t.shop_id=v.shop and t.id=v.staff
    join shops s on s.id=v.shop
    join users u on u.id=t.user_id and u.account_status='ACTIVE'
    where v.id=new.visit and v.source='ONLINE' and v.group_id is null
      and t.status='ACTIVE' and t.user_id<>v.customer and s.owner_user_id<>v.customer
      and (u.role='STAFF' or (u.role='OWNER' and u.id=s.owner_user_id))
    on conflict(visit) do nothing;
    return new;
end $$;
create trigger candidate_after_completion after insert on visit_history
for each row when (new.prior='IN_PROGRESS' and new.state='DONE')
execute function capture_review_candidate();

-- One linked performer per root in Phase 05. Keep eligibility separate from content.
create table visit_reviews (
    id uuid primary key default gen_random_uuid(),
    visit uuid not null references review_receipts,
    subject text not null check(subject in ('SALON','BARBER')),
    unique(visit,subject),
    rating smallint check(rating between 1 and 5),
    body text check(char_length(body)<=500),
    published timestamptz not null default clock_timestamp(),
    edited timestamptz,
    revision bigint not null default 0 check(revision>=0),
    visibility text not null default 'PUBLISHED' check(visibility in ('PUBLISHED','HIDDEN','REMOVED','DELETED')),
    check(case when visibility='DELETED' then rating is null and body is null else rating is not null end)
);
create index review_recent on visit_reviews(subject,published desc,id) where visibility='PUBLISHED';
