-- The legacy service image column remains readable. New assets store metadata only.
create table media_assets (
 id uuid primary key,
 provider text not null, object_key text not null,
 actor bigint not null references users(id), shop bigint references shops(id),
 kind text not null check(kind in ('COVER','GALLERY','BARBER','PORTFOLIO','SERVICE','AVATAR')),
 target bigint not null,
 state text not null check(state in ('PENDING','READY','DELETING','DELETED')),
 replaces uuid references media_assets(id),
 format text, width int, height int, bytes bigint, asset_version bigint,
 position int not null default 0,
 created timestamptz not null default clock_timestamp(),
 updated timestamptz not null default clock_timestamp(),
 expires timestamptz not null,
 inspections int not null default 0,
 retry_at timestamptz, attempts int not null default 0,
 unique(provider,object_key),
 check((kind='AVATAR' and shop is null and target=actor) or (kind<>'AVATAR' and shop is not null)),
 check(state<>'READY' or (format is not null and width is not null and height is not null and bytes is not null and asset_version is not null and format in ('jpg','jpeg','png','webp') and width>0 and height>0 and bytes>0 and asset_version>0))
);
create index media_actor_rate on media_assets(actor,created);
create index media_entity on media_assets(shop,kind,target,state,position);
create unique index media_single on media_assets(kind,target)
 where state='READY' and kind in ('COVER','BARBER','SERVICE','AVATAR');
create index media_due on media_assets(retry_at) where state='DELETING';
create index media_expiry on media_assets(expires) where state='PENDING';
