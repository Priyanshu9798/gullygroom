package com.gullygroom.operations;

import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class Retention {
    enum Kind { REVIEW, REBOOK }
    private final SalonAccess a;
    private final TransactionTemplate tx;
    private final BookingReadiness readiness;
    private final int cooldown;

    Retention(SalonAccess a, TransactionTemplate tx, BookingReadiness readiness,
              @Value("${retention.cooldown-days:7}") int days) {
        this.a=a;
        this.tx=tx;
        this.readiness=readiness;
        cooldown=Math.max(1,days);
    }

    @Transactional
    public void consent(Kind kind, boolean enabled) {
        long actor=a.customer();
        boolean review=kind==Kind.REVIEW;
        a.db.update(review ? """
            insert into booking_preferences(recipient,review_opt_in) values(?,?)
            on conflict(recipient) do update set review_opt_in=excluded.review_opt_in
            """ : """
            insert into booking_preferences(recipient,rebook_opt_in) values(?,?)
            on conflict(recipient) do update set rebook_opt_in=excluded.rebook_opt_in
            """,actor,enabled);
        if (!enabled) {
            a.db.update("""
                update retention_jobs j set status='SUPPRESSED',suppressed_by=null from review_receipts r
                where r.visit=j.visit and r.recipient=? and j.kind=? and (j.status='WAITING' or j.suppressed_by is not null)
                """,actor,kind.name());
            a.db.update("""
                update booking_inbox set obsolete=true where recipient=? and event=? and read_at is null
                """,actor,kind.name());
        }
    }

    @Scheduled(fixedDelay=30000)
    public void dispatch() {
        for(int i=0;i<25;i++) {
            if (!Boolean.TRUE.equals(tx.execute(status->process()))) return;
        }
    }

    private boolean process() {
        // Skip busy preferences and receipts. Rollback releases claims and inbox writes together.
        var jobs=a.db.queryForList("""
            select j.visit,j.kind,j.attempts,r.recipient,r.shop,p.review_opt_in,p.rebook_opt_in
            from retention_jobs j join review_receipts r on r.visit=j.visit
            join booking_preferences p on p.recipient=r.recipient
            where j.status='WAITING' and j.due<=clock_timestamp()
            order by j.due,j.visit limit 1 for update of p,r,j skip locked
            """);
        if (jobs.isEmpty()) return false;
        var job=jobs.getFirst();
        var visit=(UUID)job.get("visit");
        String kind=(String)job.get("kind");
        var transaction=org.springframework.jdbc.datasource.DataSourceUtils.getConnection(
            Objects.requireNonNull(a.db.getDataSource()));
        try {
            var save=transaction.setSavepoint();
            try {
                boolean sent=deliver(job,visit,kind);
                a.db.update("update retention_jobs set status=? where visit=? and kind=?",
                    sent?"DONE":"SUPPRESSED",visit,kind);
            } catch (RuntimeException failure) {
                transaction.rollback(save);
                a.db.update("""
                    update retention_jobs set attempts=attempts+1,due=now()+interval '5 minutes',
                    status=case when attempts>=2 then 'FAILED' else 'WAITING' end where visit=? and kind=?
                    """,visit,kind);
                org.slf4j.LoggerFactory.getLogger(Retention.class).warn("Retention dispatch failed ({})",
                    failure.getClass().getSimpleName());
            }
        } catch(java.sql.SQLException failure) {
            throw new IllegalStateException("Retention transaction failed",failure);
        } finally {
            org.springframework.jdbc.datasource.DataSourceUtils.releaseConnection(transaction,a.db.getDataSource());
        }
        return true;
    }

    private boolean deliver(Map<String,Object> job, UUID visit, String kind) {
        boolean review="REVIEW".equals(kind);
        if (!Boolean.TRUE.equals(job.get(review?"review_opt_in":"rebook_opt_in"))) return false;
        long actor=(long)job.get("recipient"),shop=(long)job.get("shop");
        if (!a.exists("""
            select 1 from review_receipts r join users u on u.id=r.recipient
            join gg_visits v on v.id=r.visit join shops s on s.id=r.shop
            where r.visit=? and r.received is not null and r.performed is not null and not r.restricted
            and u.account_status='ACTIVE' and u.role='CUSTOMER' and u.email_verified and v.state='DONE'
            and s.status='ACTIVE' and s.owner_user_id<>r.recipient
            and not exists(select from shop_staff where shop_id=r.shop and user_id=r.recipient)
            """ + (review ? """
            and r.completed+interval '720 hours'>clock_timestamp()
            and not exists(select from visit_reviews where visit=r.visit)
            """ : """
            and r.completed+interval '720 hours'<=clock_timestamp()
            and not exists(select from review_receipts n where n.recipient=r.recipient and n.shop=r.shop
              and n.received is not null and n.performed is not null and not n.restricted
              and (n.completed,n.visit)>(r.completed,r.visit))
            and not exists(select from gg_visits b where b.customer=r.recipient and b.shop=r.shop
              and b.state in ('PAY','REQUESTED','CONFIRMED','CHECKED_IN','IN_PROGRESS'))
            """),visit)) return false;
        if (!review && (!readiness.inspect(shop).ready() || a.exists("""
            select from booking_inbox where recipient=? and event='REBOOK'
            and created>clock_timestamp()-?*interval '24 hours'
            """,actor,cooldown))) return false;
        return a.db.update("""
            insert into booking_inbox(recipient,shop,visit,audience,event,occurrence,title,message,metadata,delivery)
            values(?,?,?,'CUSTOMER',?,'once',?,?,'{}','SKIPPED') on conflict do nothing
            """,actor,shop,visit,kind,review?"Review your visit":"Ready for another visit?",
            review?"Share your experience from this appointment.":"Check current services and openings.")==1;
    }
}
