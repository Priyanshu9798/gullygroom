create table review_replies(
 review uuid primary key references visit_reviews,
 actor bigint not null references users,
 body text not null check(char_length(body) between 1 and 500),
 created timestamptz not null default clock_timestamp(),
 edited timestamptz
);
create table review_reports(
 review uuid references visit_reviews, reporter bigint references users,
 primary key(review,reporter),
 category text not null check(category in ('SPAM','ABUSE','IMAGE','FAKE','PRIVACY','HARASSMENT','OTHER')),
 created timestamptz not null default clock_timestamp(),
 resolved timestamptz, moderator bigint references users, reason text
);
create index report_rate on review_reports(reporter,created desc);
create index report_open on review_reports(review) where resolved is null;
create table review_appeals(
 review uuid primary key references visit_reviews,
 body text check(char_length(body) between 1 and 500),
 created timestamptz not null default clock_timestamp(),
 status text not null default 'SUBMITTED' check(status in ('SUBMITTED','UNDER_REVIEW','ACCEPTED','REJECTED','CLOSED')),
 moderator bigint references users, resolved timestamptz, reason text
);
create table review_history(
 review uuid references visit_reviews,revision bigint not null,primary key(review,revision),
 actor bigint not null references users, recorded timestamptz not null default clock_timestamp(),
 action text not null, prior text not null, visibility text not null, reason text not null
);
create function erase_review_discussion() returns trigger language plpgsql as $$
begin
 delete from review_replies where review=new.id;
 delete from review_reports where review=new.id;
 delete from review_appeals where review=new.id;
 return new;
end $$;
create trigger erase_discussion after update of visibility on visit_reviews
for each row when (new.visibility='DELETED') execute function erase_review_discussion();
