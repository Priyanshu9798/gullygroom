create table visit_attempts(payment text primary key,visit uuid not null references gg_visits,status text not null,amount integer,updated timestamptz default now());
create index visit_attempt_lookup on visit_attempts(visit,updated);
create table visit_webhooks(digest text primary key,received timestamptz default now());
create table visit_refunds(payment text primary key,visit uuid references gg_visits not null,amount int not null check(amount>0),
 status text not null check(status in ('QUEUED','REVIEW','PENDING','PROCESSED','FAILED')),reason text not null,reference text unique,updated timestamptz default now());
create index visit_refund_queue on visit_refunds(status,updated);
create index visit_payment_lookup on gg_visits(deadline) where gateway_order is not null and payment is null;
