alter table payment_dispute_events add column actor_user_id bigint references users(id);
alter table payment_dispute_events add column detail text;
