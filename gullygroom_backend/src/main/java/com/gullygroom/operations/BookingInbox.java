package com.gullygroom.operations;

import java.util.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/notifications")
class BookingInbox {

    private final SalonAccess a;
    private final Retention retention;

    BookingInbox(SalonAccess a, Retention retention) {
        this.retention=retention;
        this.a = a;
    }

    @GetMapping("/count")
    public Object count() {
        long actor = a.actor();
        return a.one(
            "select coalesce((select revision from booking_revision where recipient=?),0) revision,(select count(*) from booking_inbox where recipient=? and not obsolete and read_at is null) unread,coalesce(max(id),0) latest from booking_inbox where recipient=? and not obsolete",
            actor,
            actor,
            actor
        );
    }

    @GetMapping
    public Object page(@RequestParam(defaultValue = "0") long before) {
        long actor = a.actor();
        var rows = a.db.queryForList(
            """
            select n.id,n.visit,n.event,n.title,n.message,n.created,n.read_at,n.audience,n.shop,
            case when v.customer=? or g.customer=? then '/account/bookings/'
            when s.owner_user_id=? then '/owner/bookings/'
            when t.user_id=? and t.status='ACTIVE' then '/staff/bookings/' end || n.visit::text link
            from booking_inbox n join gg_visits v on v.id=n.visit join shops s on s.id=v.shop
            join shop_staff t on t.id=v.staff left join gg_visits g on g.id=v.group_id
            where n.recipient=? and not n.obsolete and (?=0 or n.id<?) order by n.id desc limit 21
            """,
            actor,
            actor,
            actor,
            actor,
            actor,
            before,
            before
        );
        return Map.of(
            "rows",
            rows.subList(0, Math.min(rows.size(), 20)),
            "more",
            rows.size() > 20,
            "optional",a.one("""
                select coalesce(review_opt_in,false) review,coalesce(rebook_opt_in,false) rebook
                from (select ?::bigint recipient) u left join booking_preferences using(recipient)
                """,actor),
            "reminders",
            a.db.queryForObject(
                "select coalesce((select reminder_email from booking_preferences where recipient=?),true)",
                Boolean.class,
                actor
            ),
            "unread", a.db.queryForObject("select count(*) from booking_inbox where recipient=? and not obsolete and read_at is null",Long.class,actor)
        );
    }

    @GetMapping("/page")
    public Object pageData(@RequestParam(defaultValue="0") long before){ return page(before); }

    @PostMapping("/{id}/read")
    public Object mark(@PathVariable long id) {
        if (
            a.db.update(
                "update booking_inbox set read_at=coalesce(read_at,now()) where recipient=? and id=? and not obsolete",
                a.actor(),
                id
            ) != 1
        ) throw new AccessDeniedException("Notification unavailable");
        return count();
    }

    @PostMapping("/read-all")
    public Object all() {
        a.db.update(
            "update booking_inbox set read_at=now() where recipient=? and read_at is null and not obsolete",
            a.actor()
        );
        return count();
    }

    @PostMapping("/optional/{kind}/{enabled}")
    Object optional(@PathVariable Retention.Kind kind,@PathVariable boolean enabled) {
        retention.consent(kind,enabled);
        return Map.of("enabled",enabled);
    }

    @PostMapping("/reminders/{enabled}")
    public Object preferences(@PathVariable boolean enabled) {
        a.db.update(
            "insert into booking_preferences(recipient,reminder_email) values(?,?) on conflict(recipient) do update set reminder_email=excluded.reminder_email",
            a.actor(),
            enabled
        );
        return Map.of("reminders", enabled);
    }
}
