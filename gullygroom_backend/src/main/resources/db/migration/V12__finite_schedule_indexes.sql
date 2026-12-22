-- btree_gist computes date distances during page splits. A -infinity
-- sentinel for weekly schedules makes that operation fail on populated tables.
do $$
declare original_name text;
begin
 select conname into strict original_name from pg_constraint
 where conrelid='staff_windows'::regclass and contype='x' and pg_get_constraintdef(oid) like '%infinity%';
 execute format('alter table staff_windows drop constraint %I',original_name);
end $$;
alter table staff_windows
 add constraint no_weekly_overlap exclude using gist(staff_id with =,weekday with =,kind with =,
 tsrange(date '2000-01-01'+starts,date '2000-01-01'+ends,'[)') with &&) where(work_date is null),
 add constraint no_dated_overlap exclude using gist(staff_id with =,work_date with =,kind with =,
 tsrange(date '2000-01-01'+starts,date '2000-01-01'+ends,'[)') with &&) where(work_date is not null);
