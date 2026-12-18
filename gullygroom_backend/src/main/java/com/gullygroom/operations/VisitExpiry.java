package com.gullygroom.operations;

import org.springframework.scheduling.annotation.*;
import org.springframework.stereotype.Component;

@Component
@EnableScheduling
class VisitExpiry {

    private final SalonAccess access;

    VisitExpiry(SalonAccess access) {
        this.access = access;
    }

    @Scheduled(fixedDelay = 30000)
    public void release() {
        access.db.update(
            "update gg_visits set state='EXPIRED',actor=null,reason='Deadline elapsed' where group_id is null and state in ('REQUESTED','PAY') and deadline<=clock_timestamp()"
        );
    }
}
