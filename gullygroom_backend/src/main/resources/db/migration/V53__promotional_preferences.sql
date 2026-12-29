-- Additive consent store. No existing or new customer is opted in by default.
create table marketing_preferences (
 recipient bigint primary key references users(id) on delete cascade,
 favourite_offers boolean not null default false,
 platform_offers boolean not null default false,
 promotional_email boolean not null default false,
 favourite_enabled_at timestamptz,
 platform_enabled_at timestamptz,
 email_enabled_at timestamptz,
 updated_at timestamptz not null default clock_timestamp(),
 check (favourite_offers = (favourite_enabled_at is not null)),
 check (platform_offers = (platform_enabled_at is not null)),
 check (promotional_email = (email_enabled_at is not null))
);

create table marketing_consent_changes (
 id bigint generated always as identity primary key,
 recipient bigint not null references users(id) on delete cascade,
 preference text not null check (preference in ('favourite_offers','platform_offers','promotional_email')),
 enabled boolean not null,
 policy_version text not null,
 source text not null,
 changed_at timestamptz not null default clock_timestamp()
);
create index marketing_consent_by_recipient on marketing_consent_changes(recipient,id desc);
