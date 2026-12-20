alter table visit_reviews add column media_target bigint generated always as identity unique;
alter table media_assets drop constraint media_assets_kind_check;
alter table media_assets add constraint media_assets_kind_check
 check(kind in ('COVER','GALLERY','BARBER','PORTFOLIO','SERVICE','AVATAR','REVIEW'));

-- The authorization lock and this trigger serialize concurrent publications and privacy deletion.
create function guard_review_media() returns trigger language plpgsql as $$
begin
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
create trigger limit_review_media before insert or update of state,position on media_assets
for each row when (new.kind='REVIEW' and new.state in ('PENDING','READY'))
execute function guard_review_media();

create function retire_review_media() returns trigger language plpgsql as $$
begin
    update media_assets set state='DELETING',updated=now(),retry_at=greatest(now(),expires+interval '5 minutes')
    where kind='REVIEW' and shop=(select shop from review_receipts where visit=new.visit)
      and target=new.media_target and state in ('READY','PENDING');
    return new;
end $$;
create trigger erase_review_media after update of visibility on visit_reviews
for each row when (new.visibility='DELETED') execute function retire_review_media();
