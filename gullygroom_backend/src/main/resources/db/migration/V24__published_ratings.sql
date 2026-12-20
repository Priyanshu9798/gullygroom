-- Live projections keep publication, moderation and deletion in the same transaction.
create view eligible_ratings as
select v.id,v.visit,r.shop,r.performer,v.subject,v.rating,v.published
from visit_reviews v join review_receipts r on r.visit=v.visit
where not r.restricted and r.performed is not null and r.received is not null
 and v.visibility='PUBLISHED';
create view salon_scores as
select shop,count(*) votes,avg(rating) mean,sum(rating) points
from eligible_ratings where subject='SALON' group by shop;
create view barber_scores as
select performer,count(*) votes,avg(rating) mean
from eligible_ratings where subject='BARBER' group by performer;
