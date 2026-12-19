alter table visit_refunds
    add column attempts integer not null default 0 check (attempts >= 0),
    add column retry_at timestamptz not null default now(),
    add column last_error text;

create index visit_refund_due on visit_refunds(retry_at,updated,payment) where status='QUEUED';
