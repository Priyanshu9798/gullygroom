-- Revision zero retains pre-cutover allocation. Do not infer intent from legacy defaults.
alter table shops
  add booking_revision bigint not null default 0,
  add cleanup_floor int not null default 0 check(cleanup_floor between 0 and 120),
  add allow_walk boolean not null default true,
  add allow_group boolean not null default true;
