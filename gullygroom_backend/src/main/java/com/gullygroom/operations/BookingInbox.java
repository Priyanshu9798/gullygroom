package com.gullygroom.operations;

import java.util.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/notifications")
class BookingInbox {

    // Recheck current authority on every read. Rows remain stored for audit history.
    private static final String VISIBLE = """
        exists(select 1 from gg_visits v join shops s on s.id=v.shop
        join users u on u.id=n.recipient left join gg_visits g on g.id=v.group_id
        where v.id=n.visit and v.shop=n.shop and u.account_status='ACTIVE' and (
            (n.audience='CUSTOMER' and u.role='CUSTOMER'
                and n.event in ('REQUESTED','APPROVED','PAYMENT_REQUIRED','PAYMENT_FAILED',
                    'CONFIRMED','CANCELLED','DECLINED','RESCHEDULED','PROPOSED',
                    'REASSIGNED','REMINDER','DONE','REFUND_PROCESSED','EXPIRED',
                    'REVIEW','REBOOK','HISTORY','PAYMENT_VERIFIED','PAYMENT_PENDING',
                    'REFUND_QUEUED','REFUND_PENDING','REFUND_FAILED','REFUND_REVIEW',
                    'DISPUTE_OPEN','DISPUTE_ACTION_REQUIRED','DISPUTE_WON','DISPUTE_LOST','DISPUTE_CLOSED')
                and n.recipient=coalesce(v.customer,g.customer))
            or (n.audience='OWNER' and u.role='OWNER' and s.owner_user_id=n.recipient)
            or (n.audience='ADMIN' and u.role='ADMIN' and n.event in
                ('PAYMENT_PENDING','REFUND_FAILED','REFUND_REVIEW','SETTLEMENT_FAILED','SETTLEMENT_REVERSED',
                 'DISPUTE_OPEN','DISPUTE_ACTION_REQUIRED','DISPUTE_UNDER_REVIEW',
                 'DISPUTE_WON','DISPUTE_LOST','DISPUTE_CLOSED','RECONCILIATION_MISSING_SETTLEMENT')
                and (n.event not in ('PAYMENT_PENDING','REFUND_REVIEW')
                    or n.created<=now()-interval '15 minutes') and exists(
                select 1 from admin_allowlist al join admin_mfa_credentials m on m.user_id=u.id
                where lower(al.email)=lower(u.email) and al.active and m.enabled))
            or (n.audience='STAFF' and u.role in ('STAFF','OWNER') and exists(
                select 1 from shop_staff t where t.id=v.staff and t.shop_id=v.shop
                and t.user_id=n.recipient and t.status='ACTIVE'))
            or (n.audience='PREVIOUS' and n.event='REASSIGNED'
                and u.role in ('STAFF','OWNER') and exists(
                select 1 from shop_staff t where t.shop_id=v.shop and t.user_id=n.recipient
                and t.status='ACTIVE'))
            or (n.audience='RECEPTION' and n.event='CONFIRMED'
                and u.role in ('STAFF','OWNER') and v.actor=n.recipient
                and v.source in ('OFFLINE','WALK_IN') and exists(
                select 1 from shop_staff t where t.shop_id=v.shop and t.user_id=n.recipient
                and t.status='ACTIVE' and t.reception))
        ))
        """;

    private final SalonAccess a;
    private final Retention retention;

    BookingInbox(SalonAccess a, Retention retention) {
        this.retention=retention;
        this.a = a;
    }

    @GetMapping("/count")
    public Object count() {
        long actor = a.actor();
        String sql = "select coalesce((select revision from booking_revision where recipient=?),0) revision, "
            + "(select count(*) from booking_inbox n where n.recipient=? and not n.obsolete "
            + "and n.read_at is null and " + VISIBLE + ") unread, "
            + "coalesce((select max(n.id) from booking_inbox n where n.recipient=? "
            + "and not n.obsolete and " + VISIBLE + "),0) latest";
        return a.one(sql, actor, actor, actor);
    }

    @GetMapping
    public Object page(@RequestParam(defaultValue = "0") long before) {
        long actor = a.actor();
        var rows = a.db.queryForList(
            """
            select n.id,n.visit,n.event,n.title,n.message,n.created,n.read_at,n.audience,n.shop,
            case n.audience when 'CUSTOMER' then '/account/bookings/'
                when 'OWNER' then '/owner/bookings/'
                when 'STAFF' then '/staff/bookings/' end || n.visit::text link,
            case when n.audience in ('CUSTOMER','OWNER') and n.event='PAYMENT_VERIFIED' then
              (select p.amount from visit_attempts p where p.visit=n.visit and p.payment=n.occurrence and p.status='CAPTURED')
              when n.audience in ('CUSTOMER','OWNER') and n.event in
                ('REFUND_QUEUED','REFUND_PENDING','REFUND_PROCESSED','REFUND_FAILED','REFUND_REVIEW') then
              (select r.amount from visit_refunds r where r.visit=n.visit
                and r.payment=split_part(n.occurrence,':',1)) else null end amount_paise,
            case when n.audience='ADMIN' then '/admin/finance' else null end admin_link
            from booking_inbox n where n.recipient=? and not n.obsolete
            and (?=0 or n.id<?) and
            """ + VISIBLE + " order by n.id desc limit 21",
            actor, before, before);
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
            "unread", a.db.queryForObject("select count(*) from booking_inbox n where n.recipient=? and not n.obsolete and n.read_at is null and " + VISIBLE,Long.class,actor)
        );
    }

    @GetMapping("/page")
    public Object pageData(@RequestParam(defaultValue="0") long before){ return page(before); }

    @GetMapping("/settlement-digests")
    public Object settlementDigests(@RequestParam(defaultValue="0") long before) {
        long actor=a.ownerActor();
        var rows=a.db.queryForList("""
            select d.id,d.report_day,d.completed_count,d.completed_paise,
              d.processing_count,d.processing_paise,d.failed_count,d.reversed_count,d.created,d.read_at,
              s.name salon,s.id shop
            from settlement_digest d join shops s on s.id=d.shop
            join users u on u.id=d.recipient
            where d.recipient=? and s.owner_user_id=u.id and u.role='OWNER'
              and u.account_status='ACTIVE' and (?=0 or d.id<?)
            order by d.id desc limit 21
            """,actor,before,before);
        return Map.of("rows",rows.subList(0,Math.min(20,rows.size())),"more",rows.size()>20);
    }

    @PostMapping("/settlement-digests/{id}/read")
    public Object readSettlementDigest(@PathVariable long id) {
        long actor=a.actor();
        int changed=a.db.update("""
            update settlement_digest d set read_at=coalesce(d.read_at,now())
            from shops s join users u on u.id=s.owner_user_id
            where d.id=? and d.recipient=? and d.shop=s.id and s.owner_user_id=?
              and u.role='OWNER' and u.account_status='ACTIVE'
            """,id,actor,actor);
        if (changed!=1) throw new AccessDeniedException("Settlement summary unavailable");
        return Map.of("read",true);
    }

    @PostMapping("/{id}/read")
    public Object mark(@PathVariable long id) {
        if (
            a.db.update(
                "update booking_inbox n set read_at=coalesce(read_at,now()) where n.recipient=? and n.id=? and not n.obsolete and " + VISIBLE,
                a.actor(),
                id
            ) != 1
        ) throw new AccessDeniedException("Notification unavailable");
        return count();
    }

    @PostMapping("/read-all")
    public Object all() {
        a.db.update(
            "update booking_inbox n set read_at=now() where n.recipient=? and n.read_at is null and not n.obsolete and " + VISIBLE,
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
