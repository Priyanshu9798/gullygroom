alter table financial_journals drop constraint financial_journals_kind_check;
alter table financial_journals add constraint financial_journals_kind_check
    check (kind in ('CAPTURE','LATE_CAPTURE','REFUND','LEGACY_REFUND','RECOGNITION'));
alter table financial_entries drop constraint financial_entries_account_check;
alter table financial_entries add constraint financial_entries_account_check
    check (account in (
      'PLATFORM_CASH','SALON_PAYABLE','CUSTOMER_FEE_REVENUE','COMMISSION_REVENUE',
      'CUSTOMER_FEE_DEFERRED','COMMISSION_DEFERRED','CANCELLATION_FEE_REVENUE',
      'REFUND_PAYABLE','REFUND_EXPENSE'
    ));

-- Reclassify any capture still attached to an active service as deferred revenue.
-- This is an append-only correcting journal; existing journal rows remain untouched.
with active_capture as (
    select j.visit,j.payment,j.amount_paise,v.customer_fee_paise,v.commission_paise
    from financial_journals j join gg_visits v on v.id=j.visit
    where j.kind='CAPTURE' and v.state in ('CONFIRMED','CHECKED_IN','IN_PROGRESS')
      and not exists(select 1 from financial_journals x where x.event_key='defer-active:'||j.payment)
), inserted as (
    insert into financial_journals(event_key,visit,payment,kind,amount_paise)
    select 'defer-active:'||payment,visit,payment,'RECOGNITION',customer_fee_paise+commission_paise
    from active_capture where customer_fee_paise+commission_paise>0
    on conflict(event_key) do nothing returning id,payment
)
insert into financial_entries(journal_id,account,side,amount_paise)
select i.id,x.account,x.side,x.amount
from inserted i join active_capture c on c.payment=i.payment
cross join lateral (values
  ('CUSTOMER_FEE_REVENUE','DR',c.customer_fee_paise),
  ('CUSTOMER_FEE_DEFERRED','CR',c.customer_fee_paise),
  ('COMMISSION_REVENUE','DR',c.commission_paise),
  ('COMMISSION_DEFERRED','CR',c.commission_paise)
) x(account,side,amount) where x.amount>0;
