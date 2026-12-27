package com.gullygroom.operations;

import org.springframework.scheduling.annotation.*;
import org.springframework.stereotype.Component;

@Component
@org.springframework.context.annotation.Profile("!provisioning")
@EnableScheduling
class VisitExpiry {

    private final SalonAccess access;

    VisitExpiry(SalonAccess access) {
        this.access = access;
    }

    @Scheduled(fixedDelay = 30000)
    public void release() {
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
