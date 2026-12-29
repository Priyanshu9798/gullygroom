package com.gullygroom.operations;

import org.springframework.scheduling.annotation.*;
import org.springframework.stereotype.Component;

@Component
@org.springframework.context.annotation.Profile("!provisioning")
@EnableScheduling
class VisitExpiry {

    private final SalonAccess access;
    private final OperationalMetrics metrics;

    VisitExpiry(SalonAccess access) {
        this(access, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    VisitExpiry(SalonAccess access, OperationalMetrics metrics) {
        this.access = access;
        this.metrics = metrics;
    }

    @Scheduled(fixedDelay = 30000)
    public void release() {
        if (metrics == null) releaseWork(); else metrics.job("visit_expiry", this::releaseWork);
    }

    private void releaseWork() {
        access.db.update(
            """
            with due as (
                select id from gg_visits
                where group_id is null and state in ('REQUESTED','PAY') and deadline<=clock_timestamp()
                order by deadline,id
                for update skip locked
            )
            update gg_visits root set state='EXPIRED',actor=null,reason='Deadline elapsed'
            from due where root.id=due.id
            """
        );
    }
}
