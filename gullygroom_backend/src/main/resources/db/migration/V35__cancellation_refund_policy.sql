create table cancellation_policies (
    id bigserial primary key,
    shop_id bigint references shops(id),
    revision bigint not null default 1 check (revision>0),
    free_before_minutes integer not null check (free_before_minutes between 0 and 10080),
    late_deduction_paise bigint not null check (late_deduction_paise between 0 and 100000000),
    updated_by bigint references users(id),
    updated_at timestamptz not null default clock_timestamp()
);
create unique index cancellation_policy_global on cancellation_policies((shop_id is null)) where shop_id is null;
create unique index cancellation_policy_shop on cancellation_policies(shop_id) where shop_id is not null;
insert into cancellation_policies(shop_id,free_before_minutes,late_deduction_paise)
values(null,120,0);

create table cancellation_policy_history (
    id bigserial primary key,
    policy_id bigint not null,
    shop_id bigint,
    revision bigint not null,
    actor bigint references users(id),
    reason varchar(300) not null,
    policy jsonb not null,
    recorded_at timestamptz not null default clock_timestamp()
);
insert into cancellation_policy_history(policy_id,shop_id,revision,reason,policy)
select id,shop_id,revision,'Initial Phase 07 cancellation policy',
  jsonb_build_object('freeBeforeMinutes',free_before_minutes,'lateDeductionPaise',late_deduction_paise)
from cancellation_policies;

alter table visit_refunds add column policy_revision bigint,
    add column refund_basis varchar(32) not null default 'LEGACY',
    add column requested_by bigint references users(id);
