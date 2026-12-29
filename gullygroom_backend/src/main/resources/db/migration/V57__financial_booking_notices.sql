-- Financial messages share the durable booking inbox and its transactional commit.
-- No historical backfill or provider operation occurs during this migration.
create function financial_booking_notice(p_visit uuid, p_kind text, p_occurrence text)
returns void language plpgsql as $$
declare v gg_visits%rowtype;
        heading text;
begin
  select * into v from gg_visits where id=p_visit;
  if not found then return; end if;
  heading := case p_kind
    when 'PAYMENT_VERIFIED' then 'Payment verified'
    when 'PAYMENT_PENDING' then 'Payment verification pending'
    when 'REFUND_QUEUED' then 'Refund requested'
    when 'REFUND_PENDING' then 'Refund being processed'
    when 'REFUND_PROCESSED' then 'Refund processed'
    when 'REFUND_FAILED' then 'Refund needs attention'
    when 'REFUND_REVIEW' then 'Refund under review'
    when 'SETTLEMENT_FAILED' then 'Settlement needs attention'
    when 'SETTLEMENT_REVERSED' then 'Settlement reversal needs attention'
    when 'DISPUTE_OPEN' then 'Payment dispute opened'
    when 'DISPUTE_ACTION_REQUIRED' then 'Payment dispute needs action'
    when 'DISPUTE_UNDER_REVIEW' then 'Payment dispute under review'
    when 'DISPUTE_WON' then 'Payment dispute status updated'
    when 'DISPUTE_LOST' then 'Payment dispute status updated'
    when 'DISPUTE_CLOSED' then 'Payment dispute closed'
    else null end;
  if heading is null then return; end if;
  insert into booking_inbox(recipient,shop,visit,audience,event,occurrence,title,message,metadata,retry_at)
  select r.recipient,v.shop,v.id,r.audience,p_kind,p_occurrence,heading,
    case p_kind
      when 'PAYMENT_VERIFIED' then case when r.audience='OWNER'
        then 'A customer payment for your salon was verified. Review the current booking status.'
        else 'Your payment has been verified. Review your appointment status.' end
      when 'PAYMENT_PENDING' then case when r.audience='ADMIN'
        then 'A customer payment remains unresolved. Investigate its current status.'
        else 'We are verifying your payment. Check its status before attempting another payment.' end
      when 'REFUND_QUEUED' then 'A refund request has been recorded. It has not been completed.'
      when 'REFUND_PENDING' then case when r.audience='CUSTOMER' then 'Your refund is being processed.'
        else 'A salon booking refund is being processed.' end
      when 'REFUND_PROCESSED' then case when r.audience='CUSTOMER' then 'Your refund has been processed.'
        else 'A salon booking refund has been processed.' end
      when 'REFUND_REVIEW' then case when r.audience='CUSTOMER' then 'Your refund is under review.'
        else 'A salon booking refund is under review.' end
      when 'REFUND_FAILED' then 'A refund needs attention. Check its latest status.'
      when 'SETTLEMENT_FAILED' then 'A salon settlement needs attention.'
      when 'SETTLEMENT_REVERSED' then 'A salon settlement was reversed. Review its current status.'
      when 'DISPUTE_OPEN' then 'A payment dispute was opened.'
      when 'DISPUTE_UNDER_REVIEW' then 'A payment dispute is under review. Check its current status.'
      when 'DISPUTE_WON' then 'A payment dispute is recorded as won. Check its current status.'
      when 'DISPUTE_LOST' then 'A payment dispute is recorded as lost. Check its current status.'
      when 'DISPUTE_CLOSED' then 'A payment dispute is closed. Check its current status.'
      else 'A payment dispute requires review.' end,
    '{}'::jsonb,
    case when p_kind in ('PAYMENT_PENDING','REFUND_REVIEW')
      then now()+interval '15 minutes' else now() end
  from (
    select coalesce(v.customer,parent.customer) recipient,'CUSTOMER' audience
    from gg_visits parent where parent.id=coalesce(v.group_id,v.id)
      and p_kind in ('PAYMENT_VERIFIED','PAYMENT_PENDING','REFUND_QUEUED','REFUND_PENDING',
        'REFUND_PROCESSED','REFUND_FAILED','REFUND_REVIEW','DISPUTE_OPEN','DISPUTE_ACTION_REQUIRED',
        'DISPUTE_WON','DISPUTE_LOST','DISPUTE_CLOSED')
    union all
    select s.owner_user_id,'OWNER' from shops s where s.id=v.shop and p_kind in
      ('PAYMENT_VERIFIED','REFUND_QUEUED','REFUND_PENDING','REFUND_PROCESSED','REFUND_FAILED',
       'REFUND_REVIEW','SETTLEMENT_FAILED','SETTLEMENT_REVERSED','DISPUTE_OPEN','DISPUTE_ACTION_REQUIRED',
       'DISPUTE_WON','DISPUTE_LOST','DISPUTE_CLOSED')
    union all
    select admins.id,'ADMIN' from (
      select u.id from users u join admin_allowlist al on lower(al.email)=lower(u.email)
      join admin_mfa_credentials m on m.user_id=u.id and m.enabled
      where al.active
    ) admins where p_kind in ('PAYMENT_PENDING','REFUND_FAILED','REFUND_REVIEW','SETTLEMENT_FAILED','SETTLEMENT_REVERSED',
        'DISPUTE_OPEN','DISPUTE_ACTION_REQUIRED','DISPUTE_UNDER_REVIEW',
        'DISPUTE_WON','DISPUTE_LOST','DISPUTE_CLOSED')
  ) r join users u on u.id=r.recipient and u.account_status='ACTIVE'
  where (r.audience='CUSTOMER' and u.role='CUSTOMER')
     or (r.audience='OWNER' and u.role='OWNER')
     or (r.audience='ADMIN' and u.role='ADMIN')
  on conflict(recipient,visit,event,occurrence) do nothing;
end $$;

create function emit_financial_booking_notice() returns trigger language plpgsql as $$
begin
  if tg_table_name='visit_attempts' then
    if new.status in ('CAPTURED','REVIEW') then
      update booking_inbox set obsolete=true,delivery=case when delivery='PENDING' then 'SKIPPED' else delivery end
      where visit=new.visit and event='PAYMENT_FAILED'
        and (new.status='CAPTURED' or occurrence=new.payment) and not obsolete;
    end if;
    if new.status in ('CAPTURED','FAILED') then
      update booking_inbox set obsolete=true,delivery=case when delivery='PENDING' then 'SKIPPED' else delivery end
      where visit=new.visit and event='PAYMENT_PENDING' and occurrence=new.payment and not obsolete;
    end if;
    if new.status='CAPTURED' and (tg_op='INSERT' or old.status is distinct from new.status) then
      perform financial_booking_notice(new.visit,'PAYMENT_VERIFIED',new.payment);
    elsif new.status='REVIEW' and (tg_op='INSERT' or old.status is distinct from new.status) then
      perform financial_booking_notice(new.visit,'PAYMENT_PENDING',new.payment);
    end if;
  elsif tg_table_name='visit_refunds' then
    if tg_op='INSERT' or old.status is distinct from new.status then
      update booking_inbox set obsolete=true,delivery=case when delivery='PENDING' then 'SKIPPED' else delivery end
      where visit=new.visit and event in ('REFUND_QUEUED','REFUND_PENDING','REFUND_REVIEW',
        'REFUND_FAILED','REFUND_PROCESSED') and split_part(occurrence,':',1)=new.payment
        and event<>'REFUND_'||new.status and not obsolete;
      perform financial_booking_notice(new.visit,'REFUND_'||new.status,new.payment);
    end if;
  elsif tg_table_name='settlement_items' then
    if tg_op='UPDATE' and old.status is distinct from new.status then
      update booking_inbox set obsolete=true,
        delivery=case when delivery='PENDING' then 'SKIPPED' else delivery end
      where visit=new.visit and event in ('SETTLEMENT_FAILED','SETTLEMENT_REVERSED')
        and event<>'SETTLEMENT_'||new.status and not obsolete;
    end if;
    if new.status in ('FAILED','REVERSED') and (tg_op='INSERT' or old.status is distinct from new.status) then
      perform financial_booking_notice(new.visit,'SETTLEMENT_'||new.status,new.payment);
    end if;
  elsif tg_table_name='payment_disputes' then
    if tg_op='INSERT' or old.status is distinct from new.status then
      update booking_inbox set obsolete=true,
        delivery=case when delivery='PENDING' then 'SKIPPED' else delivery end
      where visit=new.visit and event like 'DISPUTE_%' and occurrence=new.provider_id
        and event<>'DISPUTE_'||new.status and not obsolete;
      perform financial_booking_notice(new.visit,'DISPUTE_'||new.status,new.provider_id);
    end if;
  end if;
  return new;
end $$;
create trigger financial_attempt_notice after insert or update on visit_attempts
  for each row execute function emit_financial_booking_notice();
create trigger financial_refund_notice after insert or update on visit_refunds
  for each row execute function emit_financial_booking_notice();
create trigger financial_settlement_notice after insert or update on settlement_items
  for each row execute function emit_financial_booking_notice();
create trigger financial_dispute_notice after insert or update on payment_disputes
  for each row execute function emit_financial_booking_notice();

-- Communication snapshot only. It does not alter settlement accounting.
create table settlement_digest (
  id bigserial primary key,
  recipient bigint not null references users(id),
  shop bigint not null references shops(id),
  report_day date not null,
  completed_count bigint not null,
  completed_paise bigint not null,
  processing_count bigint not null,
  processing_paise bigint not null,
  failed_count bigint not null,
  reversed_count bigint not null,
  delivery text not null default 'PENDING' check(delivery in
    ('PENDING','SENDING','ACCEPTED','FAILED','SKIPPED')),
  attempts int not null default 0,
  retry_at timestamptz not null default now(),
  claim uuid,
  provider_id text,
  accepted_at timestamptz,
  read_at timestamptz,
  created timestamptz not null default now(),
  unique(recipient,shop,report_day)
);
create index settlement_digest_delivery on settlement_digest(retry_at,id)
  where delivery in ('PENDING','SENDING');
create index settlement_digest_owner_page on settlement_digest(recipient,id desc);
create index settlement_items_updated_visit on settlement_items(updated,visit);

-- Feature activation date prevents deployment from mailing historical windows.
create table settlement_digest_control (
  singleton boolean primary key default true check(singleton),
  enabled_from date not null
);
insert into settlement_digest_control(singleton,enabled_from)
values(true,(now() at time zone 'Asia/Kolkata')::date);
