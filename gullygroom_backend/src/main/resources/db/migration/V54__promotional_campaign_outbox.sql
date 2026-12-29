-- One immutable publication identity per existing offer. Retained across edits and withdrawal.
create table promotional_campaigns (
 id bigint generated always as identity primary key,
 kind text not null check (kind in ('SALON','PLATFORM')),
 offer_id bigint not null,
 published_at timestamptz not null default clock_timestamp(),
 audience_max_id bigint not null,
 cursor_id bigint not null default 0,
 status text not null default 'PENDING' check (status in ('PENDING','DONE','CANCELLED')),
 unique(kind,offer_id),
 check (cursor_id >= 0 and audience_max_id >= 0)
);
create index promotional_campaign_pending on promotional_campaigns(id) where status='PENDING';

create table promotional_inbox (
 id bigint generated always as identity primary key,
 campaign bigint not null references promotional_campaigns(id),
 recipient bigint not null references users(id) on delete cascade,
 created_at timestamptz not null default clock_timestamp(),
 read_at timestamptz,
 delivery text not null default 'PENDING' check (delivery in ('PENDING','SENDING','ACCEPTED','FAILED','SKIPPED')),
 attempts integer not null default 0,
 retry_at timestamptz not null default now(),
 claim uuid,
 provider_id text,
 accepted_at timestamptz,
 unique(campaign,recipient)
);
create index promotional_inbox_page on promotional_inbox(recipient,id desc);
create index promotional_inbox_retry on promotional_inbox(retry_at,id)
 where delivery in ('PENDING','SENDING');

create table promotional_unsubscribe_tokens (
 token_hash char(64) primary key,
 recipient bigint not null references users(id) on delete cascade,
 expires_at timestamptz not null,
 used_at timestamptz,
 created_at timestamptz not null default clock_timestamp()
);
create index promotional_unsubscribe_expiry on promotional_unsubscribe_tokens(expires_at);

create function queue_promotional_publication() returns trigger language plpgsql as $$
begin
 if tg_op='INSERT' then
   if new.status<>'ACTIVE' then return new; end if;
 elsif old.status='ACTIVE' or new.status<>'ACTIVE' then
   return new;
 end if;
 if tg_table_name='salon_offers' and new.approved_by is not null then
   insert into promotional_campaigns(kind,offer_id,audience_max_id)
     values('SALON',new.id,coalesce((select max(id) from users),0)) on conflict do nothing;
 elsif tg_table_name='offer_campaigns' and new.benefit='CUSTOMER_FEE_WAIVER' then
   insert into promotional_campaigns(kind,offer_id,audience_max_id)
     values('PLATFORM',new.id,coalesce((select max(id) from users),0)) on conflict do nothing;
 end if;
 return new;
end $$;
create trigger promotional_salon_publication after insert or update of status on salon_offers
 for each row execute function queue_promotional_publication();
create trigger promotional_platform_publication after insert or update of status on offer_campaigns
 for each row execute function queue_promotional_publication();
