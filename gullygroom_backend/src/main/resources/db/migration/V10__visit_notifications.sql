create table visit_notifications(id bigserial primary key,visit uuid references gg_visits not null,
 event text not null,created timestamptz default now(),delivered timestamptz,attempts int default 0);
create index visit_notifications_by_visit on visit_notifications(visit,id);
create unique index visit_reminder on visit_notifications(visit) where event='REMINDER';
create function visit_notify() returns trigger language plpgsql as $$
declare label text;
begin
 if tg_table_name='visit_history' then
 label=case when new.prior=new.state then new.reason when new.state='PAY' then 'ACCEPTED · PAYMENT REQUIRED' else new.state end;
 elsif tg_table_name='visit_refunds' then label='REFUND '||new.status;
 else label='PAYMENT '||new.status;
 end if;
 insert into visit_notifications(visit,event) values(new.visit,coalesce(label,'Appointment updated'));
 return new;
end $$;
create trigger visit_notify_history after insert on visit_history for each row execute function visit_notify();
create trigger visit_notify_payment after insert or update on visit_attempts for each row execute function visit_notify();
create trigger visit_notify_refund after insert or update on visit_refunds for each row execute function visit_notify();
