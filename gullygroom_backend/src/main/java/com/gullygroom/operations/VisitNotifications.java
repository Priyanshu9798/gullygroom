package com.gullygroom.operations;

import com.gullygroom.notification.*;
import java.util.*;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
class VisitNotifications {

    final SalonAccess a;
    final EmailSender email;
    private final OperationalMetrics metrics;
    private final BookingNotificationPolicy policy = new BookingNotificationPolicy();
    private final BookingEmailTemplates templates = new BookingEmailTemplates();

    @Value("${BOOKING_EMAIL_ENABLED:false}")
    boolean enabled;

    @Value("${EMAIL_TEST_RECIPIENT_ALLOWLIST:}")
    String testRecipientAllowlist;

    @Value("${BOOKING_SITE_URL:https://gullygroom.anonymouschat.online}")
    String site;

    VisitNotifications(SalonAccess a, EmailSender email) {
        this(a, email, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    VisitNotifications(SalonAccess a, EmailSender email, OperationalMetrics metrics) {
        this.a = a;
        this.email = email;
        this.metrics = metrics;
    }

    @Scheduled(fixedDelay = 60000)
    public void send() {
        if (metrics == null) sendWork(); else metrics.job("visit_notifications", this::sendWork);
    }

    private void sendWork() {
        // Lock each candidate through the single SQL statement so a move cannot leave a stale reminder.
        a.db.execute(
            """
            select booking_event(id,'REMINDER',starts::text||':'||staff) from (
            select v.id,v.starts,v.staff from gg_visits v where state='CONFIRMED' and starts between now() and now()+interval '1 hour'
            and not exists(select from booking_inbox i where i.visit=v.id and event='REMINDER' and not obsolete)
            order by starts limit 100 for update skip locked) due
            """
        );
        if (!enabled) return;
        // A financial send may have been accepted before this worker lost its lease.
        // Preserve it for provider/operator reconciliation instead of issuing another email.
        recoverExpiredFinancialClaims();
        a.db.update(
            "update booking_inbox set delivery='FAILED' where delivery='SENDING' and retry_at<=now() and attempts>=3"
        );
        for (int i = 0; i < 20 && deliver(); i++) {
            /* claim one lease per network request */
        }
    }

    int recoverExpiredFinancialClaims() {
        int recovered = a.db.update("""
            update booking_inbox set delivery='REVIEW',claim=null,delivery_reason='LEASE_EXPIRED'
            where delivery='SENDING' and retry_at<=now()
              and event ~ '^(PAYMENT|REFUND|SETTLEMENT|DISPUTE|RECONCILIATION)_'
            """);
        if (metrics != null) metrics.delivery("booking_email", "review", recovered);
        return recovered;
    }

    boolean deliver() {
        UUID lease = UUID.randomUUID();
        var rows = a.db.queryForList(
            """
            with claimed as (
            update booking_inbox set delivery='SENDING',claim=?,attempts=attempts+1,retry_at=now()+interval '3 minutes'
            where id=(select n.id from booking_inbox n where not n.obsolete and n.retry_at<=now() and n.attempts<3
            and (?='' or exists(select 1 from users permitted where permitted.id=n.recipient
                and lower(permitted.email)=any(select lower(btrim(item))
                    from unnest(string_to_array(?,',')) as item)))
            and (n.delivery='PENDING' or (n.delivery='SENDING'
              and n.event !~ '^(PAYMENT|REFUND|SETTLEMENT|DISPUTE|RECONCILIATION)_'))
            order by n.retry_at,n.id limit 1 for update skip locked) returning *)
            select n.*,u.email,u.email_verified,u.account_status,u.role,
            coalesce(p.reminder_email,true) opted,
            n.shop=v.shop shop_matches,s.owner_user_id=n.recipient owns,
            t.user_id=n.recipient and t.status='ACTIVE' assigned,
            coalesce(v.customer,g.customer)=n.recipient booking_customer,
            exists(select 1 from shop_staff m where m.shop_id=n.shop and m.user_id=n.recipient
                and m.status='ACTIVE') member,
            exists(select 1 from shop_staff m where m.shop_id=n.shop and m.user_id=n.recipient
                and m.status='ACTIVE' and m.reception) reception,
            v.actor=n.recipient and v.source in ('OFFLINE','WALK_IN') reception_actor,
            v.state, v.starts>now() future, t.display_name,s.name salon,
            exists(select 1 from admin_allowlist al where lower(al.email)=lower(u.email) and al.active) admin_allowed,
            exists(select 1 from admin_mfa_credentials m where m.user_id=u.id and m.enabled) admin_mfa_enabled,
            exists(select 1 from visit_attempts p where p.payment=n.occurrence and p.visit=v.id
                and p.status='CAPTURED') payment_captured,
            exists(select 1 from visit_attempts p where p.payment=n.occurrence and p.visit=v.id
                and p.status='FAILED' and v.state='PAY' and v.payment is null
                and v.deadline>now()) payment_failed,
            v.payment=n.occurrence booking_payment,
            exists(select 1 from visit_attempts p where p.payment=n.occurrence and p.visit=v.id
                and p.status='REVIEW' and p.updated<=now()-interval '15 minutes'
                and v.payment is null) payment_unresolved,
            exists(select 1 from visit_refunds r where r.payment=split_part(n.occurrence,':',1)
                and r.visit=v.id and n.event='REFUND_'||r.status) refund_matches,
            exists(select 1 from settlement_items x where x.visit=v.id
                and n.event='SETTLEMENT_'||x.status and x.status in ('FAILED','REVERSED')) settlement_matches,
            exists(select 1 from payment_disputes d where d.visit=v.id and d.provider_id=n.occurrence
                and n.event='DISPUTE_'||d.status) dispute_matches,
            exists(select 1 from financial_reconciliation_incidents i
                where i.id::text=n.occurrence and i.visit=v.id and i.status='OPEN'
                and v.state='DONE' and v.payment=i.payment
                and v.payment_mode='FULL_ONLINE' and v.salon_amount_paise>0
                and exists(select 1 from visit_attempts a where a.visit=v.id
                    and a.payment=i.payment and a.status='CAPTURED')
                and not exists(select 1 from settlement_items x where x.visit=v.id)
                and not exists(select 1 from visit_refunds r where r.visit=v.id
                    and r.status in ('QUEUED','PENDING','REVIEW'))
                and not exists(select 1 from payment_disputes d where d.visit=v.id
                    and d.status in ('OPEN','UNDER_REVIEW','ACTION_REQUIRED'))) incident_matches,
            case when n.event='PAYMENT_REQUIRED' then v.token
                when n.event='PAYMENT_VERIFIED' then
                (select p.amount from visit_attempts p where p.payment=n.occurrence and p.visit=v.id and p.status='CAPTURED')
                when n.event like 'REFUND_%' then
                (select r.amount from visit_refunds r where r.payment=split_part(n.occurrence,':',1) and r.visit=v.id)
                else null end amount_paise,
            case when n.event='PAYMENT_VERIFIED' then n.occurrence
                when n.event like 'REFUND_%' then
                (select coalesce(r.reference,r.payment) from visit_refunds r
                    where r.payment=split_part(n.occurrence,':',1) and r.visit=v.id)
                when n.event in ('SETTLEMENT_FAILED','SETTLEMENT_REVERSED') then
                (select coalesce(x.transfer_id,x.payment) from settlement_items x
                    where x.visit=v.id and n.event='SETTLEMENT_'||x.status)
                when n.event like 'DISPUTE_%' then n.occurrence
                else null end financial_reference,
            case when n.event='PAYMENT_VERIFIED' then
                (select to_char(p.updated at time zone 'Asia/Kolkata','DD Mon YYYY HH12:MI AM')
                from visit_attempts p where p.payment=n.occurrence and p.visit=v.id and p.status='CAPTURED')
                else null end financial_time,
            to_char(coalesce(case when n.event='PROPOSED' then v.proposed end,v.starts)
                at time zone 'Asia/Kolkata','DD Mon YYYY') visit_date,
            to_char(coalesce(case when n.event='PROPOSED' then v.proposed end,v.starts)
                at time zone 'Asia/Kolkata','HH12:MI AM') visit_time,
            case when n.event='PAYMENT_REQUIRED' then
                to_char(v.deadline at time zone 'Asia/Kolkata','DD Mon YYYY HH12:MI AM')
                else null end payment_deadline,
            exists(select 1 from booking_inbox approval where approval.visit=v.id
                and approval.event='APPROVED') owner_approved,
            (select string_agg(name,', ' order by position) from visit_items where visit=v.id) services,
            (extract(epoch from v.finishes-v.starts)/60)::int minutes,
            v.payment is not null paid
            from claimed n join users u on n.recipient=u.id join gg_visits v on v.id=n.visit
            join shops s on s.id=n.shop left join shop_staff t on v.staff=t.id
            left join gg_visits g on g.id=v.group_id
            left join booking_preferences p on p.recipient=n.recipient
            """,
            lease,
            testRecipientAllowlist == null ? "" : testRecipientAllowlist.strip(),
            testRecipientAllowlist == null ? "" : testRecipientAllowlist.strip()
        );
        if (rows.isEmpty()) return false;
        var row = rows.getFirst();
        boolean eligible = policy.eligible(row);
        String outcome = "SKIPPED";
        String provider = null;
        String reason = null;
        if (eligible) {
            try {
                var result = email.send(template(row));
                outcome = result.accepted() ? "ACCEPTED" : "FAILED";
                provider = result.providerMessageId();
            } catch (RuntimeException failed) {
                outcome = financialEvent(row.get("event")) ? "REVIEW" : "FAILED";
                reason = "UNKNOWN_PROVIDER_OUTCOME";
            }
        }
        if ("FAILED".equals(outcome)) {
            LoggerFactory.getLogger(getClass()).warn(
                "Booking email attempt failed for notification {}",
                row.get("id")
            );
            if ((int) row.get("attempts") < 3) outcome = "PENDING";
        }
        int updated = a.db.update(
            """
            update booking_inbox set delivery=?,provider_id=?,claim=null,delivery_reason=?,
            accepted_at=case when ?='ACCEPTED' then now() end,
            retry_at=now()+interval '1 minute'*attempts*attempts where id=? and claim=?
            """,
            outcome,
            provider,
            reason,
            outcome,
            row.get("id"),
            lease
        );
        if (metrics != null && updated == 1) metrics.delivery("booking_email", switch (outcome) {
            case "ACCEPTED" -> "accepted";
            case "PENDING" -> "retry";
            case "REVIEW" -> "review";
            case "SKIPPED" -> "skipped";
            default -> "failed";
        }, 1);
        return true;
    }

    EmailMessage template(Map<String, Object> n) {
        return templates.render(n, site);
    }

    private static boolean financialEvent(Object event) {
        if (!(event instanceof String value)) return false;
        return value.startsWith("PAYMENT_") || value.startsWith("REFUND_") ||
            value.startsWith("SETTLEMENT_") || value.startsWith("DISPUTE_") ||
            value.startsWith("RECONCILIATION_");
    }
}
