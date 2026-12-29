package com.gullygroom.operations;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Detects a stored reconciliation gap; never performs a financial operation. */
@Component
class FinancialIncidentWorker {
    private final JdbcTemplate db;
    private final OperationalMetrics metrics;

    FinancialIncidentWorker(JdbcTemplate db) { this(db, null); }

    @org.springframework.beans.factory.annotation.Autowired
    FinancialIncidentWorker(JdbcTemplate db, OperationalMetrics metrics) { this.db = db; this.metrics = metrics; }

    @Scheduled(fixedDelayString="${FINANCIAL_INCIDENT_POLL_MS:300000}")
    void scan() {
        Runnable work = () -> {
            detectMissingSettlements();
            fanoutAdministrators();
        };
        if (metrics == null) work.run(); else metrics.job("financial_incidents", work);
    }

    int detectMissingSettlements() {
        return db.update("""
            insert into financial_reconciliation_incidents(visit,payment)
            select v.id,v.payment
            from visit_history h join gg_visits v on v.id=h.visit
            join visit_attempts a on a.visit=v.id and a.payment=v.payment
              and a.status='CAPTURED'
            where h.state='DONE'
              and v.state='DONE' and v.payment_mode='FULL_ONLINE'
              and v.salon_amount_paise>0
              and not exists(select 1 from settlement_items s where s.visit=v.id)
              and not exists(select 1 from visit_refunds r where r.visit=v.id
                  and r.status in ('QUEUED','PENDING','REVIEW'))
              and not exists(select 1 from payment_disputes d where d.visit=v.id
                  and d.status in ('OPEN','UNDER_REVIEW','ACTION_REQUIRED'))
              and not exists(select 1 from financial_reconciliation_incidents i where i.visit=v.id)
            group by v.id,v.payment
            having max(h.recorded)<=clock_timestamp()-interval '15 minutes'
            order by max(h.recorded) limit 100
            on conflict(visit) do nothing
            """);
    }

    int fanoutAdministrators() {
        // Recoverable across a crash between detection and fan-out; uniqueness bounds repeats.
        return db.update("""
            insert into booking_inbox(recipient,shop,visit,audience,event,occurrence,
                title,message,metadata)
            select u.id,v.shop,v.id,'ADMIN','RECONCILIATION_MISSING_SETTLEMENT',
                i.id::text,'Settlement reconciliation needs attention',
                'A completed booking has no settlement record. Review its current financial state.',
                '{}'::jsonb
            from financial_reconciliation_incidents i
            join gg_visits v on v.id=i.visit and v.state='DONE' and v.payment=i.payment
            join visit_attempts a on a.visit=v.id and a.payment=v.payment and a.status='CAPTURED'
            join users u on u.role='ADMIN' and u.account_status='ACTIVE' and u.email_verified
            join admin_allowlist al on lower(al.email)=lower(u.email) and al.active
            join admin_mfa_credentials m on m.user_id=u.id and m.enabled
            where i.status='OPEN' and v.payment_mode='FULL_ONLINE'
              and v.salon_amount_paise>0
              and not exists(select 1 from settlement_items s where s.visit=v.id)
              and not exists(select 1 from visit_refunds r where r.visit=v.id
                  and r.status in ('QUEUED','PENDING','REVIEW'))
              and not exists(select 1 from payment_disputes d where d.visit=v.id
                  and d.status in ('OPEN','UNDER_REVIEW','ACTION_REQUIRED'))
              and not exists(select 1 from booking_inbox n where n.recipient=u.id
                  and n.visit=v.id and n.event='RECONCILIATION_MISSING_SETTLEMENT'
                  and n.occurrence=i.id::text)
            order by i.opened_at,i.id,u.id limit 100
            on conflict(recipient,visit,event,occurrence) do nothing
            """);
    }
}
