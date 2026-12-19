package com.gullygroom.operations;

import com.gullygroom.notification.*;
import java.util.*;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

@Component
class VisitNotifications {

    final SalonAccess a;
    final EmailSender email;

    @Value("${BOOKING_EMAIL_ENABLED:false}")
    boolean enabled;

    @Value("${BOOKING_SITE_URL:https://gullygroom.anonymouschat.online}")
    String site;

    VisitNotifications(SalonAccess a, EmailSender email) {
        this.a = a;
        this.email = email;
    }

    @Scheduled(fixedDelay = 60000)
    public void send() {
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
        a.db.update(
            "update booking_inbox set delivery='FAILED' where delivery='SENDING' and retry_at<=now() and attempts>=3"
        );
        for (int i = 0; i < 20 && deliver(); i++) {
            /* claim one lease per network request */
        }
    }

    boolean deliver() {
        UUID lease = UUID.randomUUID();
        var rows = a.db.queryForList(
            """
            with claimed as (
            update booking_inbox set delivery='SENDING',claim=?,attempts=attempts+1,retry_at=now()+interval '3 minutes'
            where id=(select id from booking_inbox where not obsolete and delivery in ('PENDING','SENDING') and retry_at<=now() and attempts<3
            order by retry_at,id limit 1 for update skip locked) returning *)
            select n.*,u.email,u.email_verified,u.account_status,coalesce(p.reminder_email,true) opted,
            s.owner_user_id=n.recipient owns,t.user_id=n.recipient and t.status='ACTIVE' assigned,
            v.state, v.starts>now() future, t.display_name,
            (select string_agg(name,', ' order by position) from visit_items where visit=v.id) services,
            (extract(epoch from v.finishes-v.starts)/60)::int minutes,
            v.payment is not null paid
            from claimed n join users u on n.recipient=u.id join gg_visits v on v.id=n.visit
            join shops s on s.id=n.shop join shop_staff t on v.staff=t.id left join booking_preferences p on p.recipient=n.recipient
            """,
            lease
        );
        if (rows.isEmpty()) return false;
        var row = rows.getFirst();
        String audience = (String) row.get("audience");
        String event = (String) row.get("event");
        boolean eligible =
            Boolean.TRUE.equals(row.get("email_verified")) &&
            "ACTIVE".equals(row.get("account_status")) &&
            (!audience.equals("OWNER") || Boolean.TRUE.equals(row.get("owns"))) &&
            (!audience.equals("STAFF") || Boolean.TRUE.equals(row.get("assigned"))) &&
            (!event.equals("REMINDER") ||
                (Boolean.TRUE.equals(row.get("opted")) &&
                    Boolean.TRUE.equals(row.get("future")) &&
                    "CONFIRMED".equals(row.get("state")))) &&
            (!event.equals("PAYMENT_REQUIRED") || "PAY".equals(row.get("state")));
        String outcome = "SKIPPED";
        String provider = null;
        if (eligible) {
            try {
                var result = email.send(template(row));
                outcome = result.accepted() ? "ACCEPTED" : "FAILED";
                provider = result.providerMessageId();
            } catch (RuntimeException failed) {
                outcome = "FAILED";
            }
        }
        if ("FAILED".equals(outcome)) {
            LoggerFactory.getLogger(getClass()).warn(
                "Booking email attempt failed for notification {}",
                row.get("id")
            );
            if ((int) row.get("attempts") < 3) outcome = "PENDING";
        }
        a.db.update(
            """
            update booking_inbox set delivery=?,provider_id=?,claim=null,accepted_at=case when ?='ACCEPTED' then now() end,
            retry_at=now()+interval '1 minute'*attempts*attempts where id=? and claim=?
            """,
            outcome,
            provider,
            outcome,
            row.get("id"),
            lease
        );
        return true;
    }

    EmailMessage template(Map<String, Object> n) {
        String audience = (String) n.get("audience");
        String link = switch (audience) {
            case "CUSTOMER" -> "/account/bookings/" + n.get("visit");
            case "OWNER" -> "/owner/bookings/" + n.get("visit");
            case "STAFF" -> "/staff/bookings/" + n.get("visit");
            default -> "/staff/dashboard";
        };
        String text = n.get("message") + "\nReference " + n.get("visit");
        if (!Set.of("PREVIOUS", "RECEPTION").contains(audience)) {
            text +=
                "\n" +
                n.get("services") +
                " · " +
                n.get("minutes") +
                " minutes\nBarber " +
                n.get("display_name") +
                "\nCurrent status " +
                n.get("state");
            if (!audience.equals("STAFF") && Boolean.TRUE.equals(n.get("paid"))) text += "\nPayment captured";
        }
        String url = site + link;
        return new EmailMessage(
            (String) n.get("email"),
            "GullyGroom · " + n.get("title"),
            "<p>" +
                HtmlUtils.htmlEscape(text).replace("\n", "<br>") +
                "</p><a href=\"" +
                HtmlUtils.htmlEscape(url) +
                "\">Open dashboard</a>",
            text + "\n" + url
        );
    }
}
