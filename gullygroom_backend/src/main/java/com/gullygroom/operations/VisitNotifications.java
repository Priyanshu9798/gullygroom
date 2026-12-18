package com.gullygroom.operations;

import com.gullygroom.notification.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
class VisitNotifications {

    final SalonAccess a;
    final EmailSender email;

    @Value("${BOOKING_EMAIL_ENABLED:false}")
    boolean enabled;

    VisitNotifications(SalonAccess a, EmailSender email) {
        this.a = a;
        this.email = email;
    }

    @Scheduled(fixedDelay = 60000)
    public void send() {
        a.db.update(
            "insert into visit_notifications(visit,event) select id,'REMINDER' from gg_visits where state='CONFIRMED' and starts between now() and now()+interval '1 hour' on conflict do nothing"
        );
        if (!enabled) return;
        for (var event : a.db.queryForList(
            "select n.id,n.attempts,u.email from visit_notifications n join gg_visits v on v.id=n.visit join users u on v.customer=u.id where n.delivered is null and n.attempts<3 and u.email_verified order by n.id limit 10"
        )) {
            var id = event.get("id");
            if (
                a.db.update(
                    "update visit_notifications set attempts=attempts+1 where id=? and attempts=? and delivered is null",
                    id,
                    event.get("attempts")
                ) != 1
            ) continue;
            String text = "Open My appointments in GullyGroom for the latest details.";
            try {
                if (
                    email
                        .send(new EmailMessage((String) event.get("email"), "Appointment update", text, text))
                        .accepted()
                ) a.db.update("update visit_notifications set delivered=now() where id=?", id);
            } catch (RuntimeException ignored) {
                /* The committed outbox retains failed deliveries for retry. */
            }
        }
    }
}
