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

create or replace function guard_review_media() returns trigger language plpgsql as $$
begin
    perform 1 from review_receipts where visit=(
        select visit from visit_reviews where media_target=new.target
    ) for update;
    perform 1 from visit_reviews v join review_receipts r on r.visit=v.visit
    where v.media_target=new.target and r.shop=new.shop and r.recipient=new.actor
      and v.visibility='PUBLISHED' and not r.restricted and v.published+interval '48 hours'>clock_timestamp()
    for update of v;
    if not found then raise exception 'Review cannot accept media' using errcode='23514'; end if;
    if new.state='READY' and (select count(*) from media_assets where kind='REVIEW'
        and target=new.target and state='READY' and id<>new.id)>=3 then
        raise exception 'Review media limit' using errcode='23514';
    end if;
    return new;
end $$;
