-- BE.7 financial email delivery REVIEW. Unknown provider outcomes are not retried.
alter table booking_inbox drop constraint booking_inbox_delivery_check;
alter table booking_inbox add constraint booking_inbox_delivery_check
  check(delivery in ('PENDING','SENDING','ACCEPTED','FAILED','SKIPPED','REVIEW'));
alter table booking_inbox add column delivery_reason text;
create index booking_inbox_financial_review_age on booking_inbox(created)
  where delivery='REVIEW' and event ~ '^(PAYMENT|REFUND|SETTLEMENT|DISPUTE|RECONCILIATION)_';
create index booking_inbox_financial_pending_age on booking_inbox(created)
  where delivery='PENDING' and not obsolete
    and event ~ '^(PAYMENT|REFUND|SETTLEMENT|DISPUTE|RECONCILIATION)_';

alter table settlement_digest drop constraint settlement_digest_delivery_check;
alter table settlement_digest add constraint settlement_digest_delivery_check
  check(delivery in ('PENDING','SENDING','ACCEPTED','FAILED','SKIPPED','REVIEW'));
alter table settlement_digest add column delivery_reason text;
create index settlement_digest_review_age on settlement_digest(created) where delivery='REVIEW';
create index settlement_digest_pending_age on settlement_digest(created) where delivery='PENDING';

-- Incident observation only. This table never changes settlement or provider state.
create table financial_reconciliation_incidents (
  id bigserial primary key,
  visit uuid not null unique references gg_visits(id),
  payment text not null references visit_attempts(payment),
  kind text not null default 'MISSING_SETTLEMENT'
    check(kind='MISSING_SETTLEMENT'),
  status text not null default 'OPEN' check(status in ('OPEN','RESOLVED')),
  opened_at timestamptz not null default clock_timestamp(),
  resolved_at timestamptz,
  resolved_by bigint references users(id),
  check((status='OPEN' and resolved_at is null and resolved_by is null)
    or (status='RESOLVED' and resolved_at is not null and resolved_by is not null))
);
create index financial_reconciliation_open_age
  on financial_reconciliation_incidents(opened_at,id) where status='OPEN';
create index visit_history_done_recorded
  on visit_history(recorded,visit) where state='DONE';
