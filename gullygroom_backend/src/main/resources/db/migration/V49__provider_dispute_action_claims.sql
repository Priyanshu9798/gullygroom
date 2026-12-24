create table provider_dispute_action_claims (
    provider_id text primary key references payment_disputes(provider_id),
    action text not null check(action in ('CONTEST','ACCEPT')),
    status text not null check(status in ('CLAIMED','CONFIRMED','NEEDS_RECONCILIATION')),
    actor_user_id bigint not null references users(id),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);
