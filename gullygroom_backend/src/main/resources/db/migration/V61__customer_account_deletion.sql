create table account_deletion_requests (
    id uuid primary key,
    user_id bigint not null references users(id),
    token_hash char(64) not null unique,
    reason varchar(500) not null,
    status text not null check (status in ('PENDING','RESTORED','EXPIRED')),
    requested_at timestamptz not null,
    restore_until timestamptz not null,
    restored_at timestamptz
);

create unique index account_deletion_one_pending_per_user
    on account_deletion_requests(user_id) where status='PENDING';

create index account_deletion_pending_expiry
    on account_deletion_requests(restore_until) where status='PENDING';
