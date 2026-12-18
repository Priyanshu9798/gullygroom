package com.gullygroom.operations;

import com.gullygroom.operations.Allocation.*;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/visits")
@Transactional
class Visits {

    private final SalonAccess a;
    private final Allocation availability;
    private final Clock clock;
    private final VisitPayments payments;

    Visits(SalonAccess a, Allocation availability, Clock clock, VisitPayments payments) {
        this.payments = payments;
        this.a = a;
        this.availability = availability;
        this.clock = clock;
    }

    private long customer() {
        long id = a.actor();
        if (
            !a.exists("select 1 from users where id=? and role='CUSTOMER' and account_status='ACTIVE'", id)
        ) throw new AccessDeniedException("Customer account required");
        return id;
    }

    private void require(boolean ok) {
        if (!ok) throw new ResponseStatusException(HttpStatus.CONFLICT, "Refresh and check this slot again");
    }

    private void expire() {
        a.db.update(
            "update gg_visits set state='EXPIRED',actor=null,reason='Deadline elapsed' where group_id is null and state in ('REQUESTED','PAY') and deadline<=clock_timestamp()"
        );
    }

    @GetMapping("/walk-menu/{shop}")
    public Object walkMenu(@PathVariable long shop) {
        a.owner(shop);
        return a.db.queryForList(
            "select t.id staff,t.display_name barber,x.id service,x.name treatment,c.id chair,c.number seat from staff_services f join shop_staff t on t.id=f.staff_id join shop_services x on x.id=f.service_id join shop_chairs c on c.shop_id=f.shop_id where f.shop_id=? and f.active and t.bookable and t.status='ACTIVE' and x.status='ACTIVE' and c.status='ACTIVE' order by x.name,t.display_name,c.number",
            shop
        );
    }

    @GetMapping("/menu")
    public Object menu(@RequestParam String slug) {
        customer();
        return a.db.queryForList(
            """
            select s.id shop,s.name salon,s.instant_booking instant,t.id staff,t.display_name barber,
            x.id service,x.name treatment,c.id chair,c.number seat
            from shops s join staff_services f on f.shop_id=s.id and f.active
            join shop_staff t on t.id=f.staff_id and t.status='ACTIVE' and t.bookable
            join shop_services x on x.id=f.service_id and x.status='ACTIVE'
            join shop_chairs c on c.shop_id=s.id and c.status='ACTIVE'
            where s.slug=? and s.status='ACTIVE' order by x.name,t.display_name,c.number
            """,
            slug
        );
    }

    @Value("${BOOKING_PAYMENT_MINUTES:10}")
    int payMinutes;

    @Value("${BOOKING_APPROVAL_MINUTES:10}")
    int approvalMinutes;

    record Hold(
        UUID id,
        Pick pick,
        BigDecimal price,
        Instant release,
        boolean instant,
        String notes,
        int token,
        boolean additional
    ) {}

    record Search(Pick pick, LocalDate date) {}

    @PostMapping("/slots")
    public List<Quote> slots(@RequestBody Search search) {
        return availability.find(search.pick, search.date, customer(), null, false);
    }

    @PostMapping("/quote")
    public Quote quote(@RequestBody Pick p) {
        return availability.quote(p, customer(), null, false);
    }

    static String hash(Object value) {
        try {
            return HexFormat.of().formatHex(
                java.security.MessageDigest.getInstance("SHA-256").digest(
                    value.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)
                )
            );
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    void snapshot(UUID id, Quote q) {
        int index = 0;
        for (var item : q.items()) {
            var terms = item.terms();
            a.db.update(
                "insert into visit_items values(?,?,?,?,?,?,?)",
                id,
                index++,
                item.serviceId(),
                item.name(),
                terms.price(),
                terms.duration(),
                terms.buffer()
            );
        }
    }

    @PostMapping
    public Object hold(@RequestBody Hold h) {
        long user = customer();
        Pick p = h.pick();
        require(
            p != null && h.id() != null && h.price() != null && h.notes() != null && h.notes().length() <= 300
        );
        a.db.queryForMap("select id from users where id=? for update", user);
        if (
            a.exists(
                "select 1 from gg_visits where id=? and customer=? and fingerprint=?",
                h.id(),
                user,
                hash(h)
            )
        ) return Map.of("id", h.id());
        require(!a.exists("select 1 from gg_visits where id=?", h.id()));
        boolean instant = Boolean.TRUE.equals(
            a.one("select instant_booking from shops where id=? for update", p.shop()).get("instant_booking")
        );
        expire();
        require(
            a.db.queryForObject(
                "select count(*) from visit_history h join gg_visits g on h.visit=g.id where g.customer=? and h.prior is null and h.recorded>now()-interval '1 hour'",
                Integer.class,
                user
            ) < 12
        );
        require(!a.exists("select 1 from gg_visits where customer=? and state in ('PAY','REQUESTED')", user));
        require(
            a.db.queryForObject(
                "select count(*) from gg_visits where customer=? and state='CONFIRMED' and finishes>clock_timestamp()",
                Long.class,
                user
            ) < 3
        );
        var r = quote(p);
        require(
            r.additional() == h.additional() &&
                r.pick().equals(p) &&
                h.token() == r.token() &&
                r.price().compareTo(h.price()) == 0 &&
                r.release().equals(h.release()) &&
                h.instant() == instant
        );
        a.db.update(
            """
            insert into gg_visits(id,customer,shop,staff,chair,service,starts,finishes,released,price,token,notes,state,actor,fingerprint,additional,deadline)
            values(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,least(?::timestamptz,clock_timestamp()+? * interval '1 minute'))
            """,
            h.id(),
            user,
            p.shop(),
            p.staff(),
            p.chair(),
            p.services().getFirst(),
            Timestamp.from(p.start()),
            Timestamp.from(r.completion()),
            Timestamp.from(r.release()),
            r.price(),
            r.token(),
            h.notes(),
            instant ? "PAY" : "REQUESTED",
            user,
            hash(h),
            r.additional(),
            Timestamp.from(p.start()),
            instant ? payMinutes : approvalMinutes
        );
        snapshot(h.id(), r);
        return Map.of("id", h.id());
    }

    record Walk(UUID id, Pick pick, String name, String phone, String method, boolean offline) {}

    @PostMapping("/walk")
    public Object walk(@RequestBody Walk w) {
        require(
            w.id != null &&
                w.pick != null &&
                w.name != null &&
                !w.name.isBlank() &&
                w.name.length() <= 80 &&
                (w.phone == null || w.phone.isBlank() || w.phone.matches("[+]?[0-9]{8,15}")) &&
                w.method != null &&
                Set.of("CASH", "CARD", "UPI", "UNPAID").contains(w.method)
        );
        long shop = w.pick.shop();
        a.lock(shop);
        if (
            a.exists("select 1 from gg_visits where id=? and shop=? and fingerprint=?", w.id, shop, hash(w))
        ) return Map.of("id", w.id);
        expire();
        var q = availability.quote(w.pick, 0, null, true);
        var p = q.pick();
        a.db.update(
            "insert into gg_visits(id,shop,staff,chair,service,starts,finishes,released,price,token,notes,state,deadline,actor,guest,phone,method,source,fingerprint) values(?,?,?,?,?,?,?,?,?,0,'','CONFIRMED',?,?,?,?,?,?,?)",
            w.id,
            shop,
            p.staff(),
            p.chair(),
            p.services().getFirst(),
            Timestamp.from(p.start()),
            Timestamp.from(q.completion()),
            Timestamp.from(q.release()),
            q.price(),
            Timestamp.from(p.start()),
            a.actor(),
            w.name,
            w.phone,
            w.method,
            w.offline ? "OFFLINE" : "WALK_IN",
            hash(w)
        );
        snapshot(w.id, q);
        return Map.of("id", w.id, "quote", q);
    }

    record Guest(String name, List<Long> services) {}

    record Group(Hold primary, List<Guest> guests, boolean parallel, String signature) {}

    @PostMapping("/group")
    public Object group(@RequestBody Group g) {
        var h = g.primary;
        require(h != null && g.guests != null && !g.guests.isEmpty() && g.guests.size() <= 5);
        long user = customer();
        a.one("select id from users where id=? for update", user);
        String fingerprint = hash(g);
        if (
            a.exists(
                "select 1 from gg_visits where customer=? and id=? and fingerprint=?",
                user,
                h.id,
                fingerprint
            )
        ) return Map.of("id", h.id);
        require(!a.exists("select 1 from gg_visits where id=?", h.id));
        hold(h);
        var root = a.one("select * from gg_visits where id=?", h.id);
        var quotes = new ArrayList<Quote>();
        BigDecimal total = h.price;
        Instant cursor = h.release;
        long shop = h.pick.shop();
        int step = a.db.queryForObject("select slot_minutes from shops where id=?", Integer.class, shop);
        for (var guest : g.guests) {
            require(
                guest != null && guest.name != null && !guest.name.isBlank() && guest.name.length() <= 80
            );
            var local = cursor.atZone(availability.schedule.zone(shop));
            var start = g.parallel
                ? h.pick.start()
                : local.plusMinutes((step - (local.getMinute() % step)) % step).toInstant();
            var q = availability.quote(new Pick(shop, 0, 0, guest.services, Mode.AUTO, start), 0, null, true);
            UUID id = UUID.randomUUID();
            a.db.update(
                "insert into gg_visits(id,shop,staff,chair,service,starts,finishes,released,price,token,notes,state,deadline,actor,group_id,guest,source) values(?,?,?,?,?,?,?,?,?,0,'',?,?,?,?,?,'GROUP')",
                id,
                shop,
                q.pick().staff(),
                q.pick().chair(),
                guest.services.getFirst(),
                Timestamp.from(start),
                Timestamp.from(q.completion()),
                Timestamp.from(q.release()),
                q.price(),
                root.get("state"),
                root.get("deadline"),
                user,
                h.id,
                guest.name
            );
            snapshot(id, q);
            quotes.add(q);
            total = total.add(q.price());
            cursor = q.release();
        }
        String signature = hash(quotes);
        if (g.signature == null) {
            org.springframework.transaction.interceptor.TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            return Map.of("total", total, "signature", signature, "guests", quotes);
        }
        require(signature.equals(g.signature));
        a.db.update("update gg_visits set fingerprint=? where id=?", fingerprint, h.id);
        return Map.of("id", h.id);
    }

    @GetMapping
    public Object list(
        @RequestParam(defaultValue = "false") boolean owner,
        @RequestParam(defaultValue = "false") boolean staff
    ) {
        long id = owner || staff ? a.actor() : customer();
        String scope = staff
            ? "t.user_id=? and t.status='ACTIVE' and exists(select 1 from users where id=t.user_id and account_status='ACTIVE')"
            : owner
              ? "s.owner_user_id=? and exists(select 1 from users where id=s.owner_user_id and role='OWNER' and account_status='ACTIVE')"
              : "coalesce(v.customer,(select g.customer from gg_visits g where g.id=v.group_id))=?";
        var rows = a.db.queryForList(
            """
                       select v.id,(select string_agg(to_char(n.created at time zone 'Asia/Kolkata','DD Mon HH24:MI')||' '||n.event,' → ' order by n.id) from visit_notifications n where n.visit=v.id) timeline,
            (select status from visit_attempts where visit=v.id order by updated desc limit 1) payment_status,v.source,v.method,v.group_id,v.guest,exists(select 1 from gg_visits g where g.group_id=v.id) grouped,(select status from visit_refunds where visit=v.id order by updated desc limit 1) refund,v.reason,v.proposed,v.estimate,v.additional,s.slug,v.shop,v.staff,s.name salon,t.display_name barber,(select string_agg(i.name,', ' order by position) from visit_items i where i.visit=v.id) treatment,c.number seat,v.price,v.token,v.notes,
                       v.starts,v.finishes,v.deadline,v.payment is not null paid,v.gateway_order is not null ordered,
                       case when v.state in ('PAY','REQUESTED') and v.deadline<=clock_timestamp() then 'EXPIRED' else v.state end state
                       from gg_visits v join shops s on s.id=v.shop join shop_staff t on t.id=v.staff
                       join shop_services x on x.id=v.service join shop_chairs c on c.id=v.chair where
                       """ +
                scope +
                " order by case when v.finishes>=now() then 0 else 1 end,abs(extract(epoch from v.starts-now())) limit 300",
            id
        );
        for (var row : rows)
            for (String k : List.of("starts", "finishes", "deadline"))
                row.put(k, ((Timestamp) row.get(k)).toInstant().toString());
        return Map.of(
            "rows",
            rows,
            "shops",
            owner
                ? a.db.queryForList(
                      "select id,name,slot_minutes,notice_minutes,advance_days,grace_minutes,instant_booking instant from shops where owner_user_id=?",
                      id
                  )
                : List.of()
        );
    }

    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PostMapping("/policy/{shop}/{instant}")
    public void policy(@PathVariable long shop, @PathVariable boolean instant) {
        a.lock(shop);
        a.db.update("update shops set instant_booking=? where id=?", instant, shop);
    }

    record Decision(String reason, Instant time) {}

    record Rules(int step, int notice, int days, int grace) {}

    @PostMapping("/rules/{shop}")
    public void rules(@PathVariable long shop, @RequestBody Rules r) {
        a.lock(shop);
        a.db.update(
            "update shops set slot_minutes=?,notice_minutes=?,advance_days=?,grace_minutes=? where id=?",
            r.step,
            r.notice,
            r.days,
            r.grace,
            shop
        );
    }

    @PostMapping("/{id}/{action}")
    public Object action(
        @PathVariable UUID id,
        @PathVariable String action,
        @RequestBody(required = false) Decision body
    ) {
        var v = a.one("select * from gg_visits where id=? for update", id);
        long shop = (long) v.get("shop");
        long actor = a.actor();
        boolean attendance = Set.of("checkin", "start", "finish", "delay").contains(action);
        boolean assigned =
            attendance &&
            a.exists(
                "select 1 from shop_staff t join users u on u.id=t.user_id where t.shop_id=? and t.id=? and u.id=? and u.account_status='ACTIVE' and t.status='ACTIVE'",
                shop,
                v.get("staff"),
                actor
            );
        if (
            !assigned &&
            (attendance || Set.of("approve", "decline", "stop", "noshow", "propose").contains(action))
        ) a.owner(shop);
        else if (!assigned) require(Objects.equals(v.get("customer"), customer()));
        String state = (String) v.get("state");
        boolean pending = Set.of("REQUESTED", "PAY").contains(state);
        Instant now = clock.instant(),
            start = ((Timestamp) v.get("starts")).toInstant();
        boolean fresh = ((Timestamp) v.get("deadline")).toInstant().isAfter(now);
        String reason = body == null || body.reason == null ? action : body.reason.strip();
        require(reason.length() <= 300);
        if (!attendance && !action.equals("noshow")) require(v.get("group_id") == null);
        if (Set.of("reschedule", "propose", "acceptProposal").contains(action)) require(
            !a.exists("select 1 from gg_visits where group_id=?", id)
        );
        if (action.equals("order")) {
            require(state.equals("PAY") && fresh);
            return payments.order(v);
        }
        if (action.equals("delay")) {
            require(
                Set.of("CHECKED_IN", "IN_PROGRESS", "CONFIRMED").contains(state) &&
                    body != null &&
                    body.time != null &&
                    body.time.isAfter(((Timestamp) v.get("finishes")).toInstant()) &&
                    body.time.isBefore(start.plusSeconds(86400))
            );
            Timestamp estimate = Timestamp.from(body.time);
            boolean impact = a.exists(
                "select 1 from gg_visits where id<>? and (staff=? or chair=?) and starts>=? and starts<? and state not in ('EXPIRED','DONE','DECLINED','CANCELLED','NO_SHOW')",
                id,
                v.get("staff"),
                v.get("chair"),
                v.get("released"),
                Timestamp.from(
                    body.time.plus(
                        Duration.between(
                            ((Timestamp) v.get("finishes")).toInstant(),
                            ((Timestamp) v.get("released")).toInstant()
                        )
                    )
                )
            );
            a.db.update(
                "update gg_visits set estimate=?,reason=?,actor=? where id=?",
                estimate,
                impact ? "Delay affects next appointment" : "Delay reported",
                actor,
                id
            );
            return Map.of("impact", impact);
        }
        if (action.equals("sync")) return payments.sync(v);
        if (action.equals("reschedule") || action.equals("acceptProposal")) {
            require(
                start.isAfter(now) && (state.equals("CONFIRMED") || (state.equals("REQUESTED") && fresh))
            );
            Instant target =
                action.equals("acceptProposal") && v.get("proposed") instanceof Timestamp proposed
                    ? proposed.toInstant()
                    : body == null
                      ? null
                      : body.time;
            require(target != null && (!action.equals("acceptProposal") || v.get("proposed") != null));
            a.one("select id from shops where id=? for update", shop);
            var services = a.db.queryForList(
                "select service from visit_items where visit=? order by position",
                Long.class,
                id
            );
            var q = availability.quote(
                new Pick(shop, (long) v.get("staff"), 0, services, Mode.SPECIFIC, target),
                actor,
                id,
                false
            );
            require(
                q.price().compareTo((BigDecimal) v.get("price")) == 0 &&
                    Duration.between(start, ((Timestamp) v.get("released")).toInstant()).equals(
                        Duration.between(target, q.release())
                    )
            );
            a.db.update(
                "update gg_visits set starts=?,finishes=?,released=?,chair=?,proposed=null,actor=?,reason=?,deadline=least(deadline,?) where id=?",
                Timestamp.from(target),
                Timestamp.from(q.completion()),
                Timestamp.from(q.release()),
                q.pick().chair(),
                actor,
                reason,
                Timestamp.from(target),
                id
            );
            return Map.of("state", state);
        }
        if (action.equals("propose") || action.equals("rejectProposal")) {
            require(state.equals("CONFIRMED") || (state.equals("REQUESTED") && fresh));
            boolean propose = action.equals("propose");
            require(
                propose
                    ? body != null && body.time != null && body.time.isAfter(now)
                    : v.get("proposed") != null
            );
            a.db.update(
                "update gg_visits set proposed=?,actor=?,reason=? where id=?",
                propose ? Timestamp.from(body.time) : null,
                actor,
                reason,
                id
            );
            return Map.of("state", state);
        }
        String next = switch (action) {
            case "approve" -> {
                require(state.equals("REQUESTED") && fresh);
                yield "PAY";
            }
            case "decline" -> {
                require(state.equals("REQUESTED") && fresh && !reason.isBlank());
                yield "DECLINED";
            }
            case "stop", "cancel" -> {
                require(((pending && fresh) || state.equals("CONFIRMED")) && start.isAfter(now));
                yield "CANCELLED";
            }
            case "checkin" -> {
                require(state.equals("CONFIRMED") && !now.isBefore(start.minusSeconds(1800)));
                yield "CHECKED_IN";
            }
            case "start" -> {
                require(state.equals("CHECKED_IN") && !now.isBefore(start));
                yield "IN_PROGRESS";
            }
            case "finish" -> {
                require(state.equals("IN_PROGRESS"));
                yield "DONE";
            }
            case "noshow" -> {
                require(
                    state.equals("CONFIRMED") &&
                        !now.isBefore(
                            start.plusSeconds(
                                60L *
                                    a.db.queryForObject(
                                        "select grace_minutes from shops where id=?",
                                        Integer.class,
                                        shop
                                    )
                            )
                        )
                );
                yield "NO_SHOW";
            }
            default -> throw new AccessDeniedException("Invalid action");
        };
        a.db.update(
            "update gg_visits set state=?,actor=?,reason=?,proposed=null,deadline=case when ?='PAY' then least(starts,clock_timestamp()+? * interval '1 minute') else deadline end where id=?",
            next,
            actor,
            reason,
            next,
            payMinutes,
            id
        );
        if (next.equals("CANCELLED") && v.get("payment") != null) a.db.update(
            "insert into visit_refunds(payment,visit,amount,status,reason) values(?,?,?,'QUEUED',?) on conflict do nothing",
            v.get("payment"),
            id,
            v.get("token"),
            reason
        );
        return Map.of("state", next);
    }

    static boolean captured(Map<?, ?> pay, String order, int token) {
        return (
            order != null &&
            order.equals(pay.get("order_id")) &&
            "captured".equals(pay.get("status")) &&
            "INR".equals(pay.get("currency")) &&
            Integer.toString(token).equals(String.valueOf(pay.get("amount"))) &&
            "0".equals(String.valueOf(pay.get("amount_refunded"))) &&
            pay.get("id") instanceof String pid &&
            pid.matches("pay_[A-Za-z0-9]+")
        );
    }
}
