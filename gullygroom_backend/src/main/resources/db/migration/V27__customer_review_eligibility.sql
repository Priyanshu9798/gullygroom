-- Live projections keep publication, moderation and deletion in the same transaction.
create or replace view eligible_ratings as
select v.id,v.visit,r.shop,r.performer,v.subject,v.rating,v.published
from visit_reviews v join review_receipts r on r.visit=v.visit
where not r.restricted and r.received is not null
 and v.visibility='PUBLISHED';

-- REVIEW fires once at receipt. REBOOK retains the original dual-confirmation rule.
-- Do not retrospectively send messages for old confirmations or later opt-ins.
create or replace function enqueue_retention() returns trigger language plpgsql as $$
begin
    insert into retention_jobs(visit,kind,due)
    select new.visit,k.kind,k.due from booking_preferences p
    cross join lateral (values
      ('REVIEW',p.review_opt_in and old.received is null,clock_timestamp()),
      ('REBOOK',p.rebook_opt_in and new.performed is not null,new.completed+interval '720 hours')
    ) k(kind,enabled,due)
    where p.recipient=new.recipient and k.enabled
    on conflict do nothing;
    return new;
end $$;
drop trigger retention_after_proof on review_receipts;
create trigger retention_after_proof after update on review_receipts
for each row when (not new.restricted and new.received is not null and
    (old.received is null or (old.performed is null and new.performed is not null)))
execute function enqueue_retention();
