package com.gullygroom.operations;

import com.gullygroom.operations.Allocation.*;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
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
    private final VisitActions actions;
    private final PricingService pricing;
    private final OfferCampaigns offers;
    private final SalonOffers salonOffers;
    private PlatformBookingSettings platformSettings;

    Visits(SalonAccess a, Allocation availability, VisitActions actions, PricingService pricing, OfferCampaigns offers, SalonOffers salonOffers) {
        this.a = a;
        this.availability = availability;
        this.actions = actions;
        this.pricing = pricing;
        this.offers=offers;
        this.salonOffers=salonOffers;
    }

    private void require(boolean ok) {
        if (!ok) throw new com.gullygroom.common.exception.ConflictException(
            "Refresh and check this slot again"
        );
    }

    private void expireBlockingHolds(Long customer, Quote quote) {
        Pick pick = quote.pick();
        // Expire the root so the existing group trigger releases all its guest rows together.
        // Use the scheduled resource range here because it is the range the exclusion constraints protect.
        a.db.update(
            """
            with affected as (
                select distinct coalesce(v.group_id,v.id) as root_id
                from gg_visits v
                where v.state in ('REQUESTED','PAY') and v.deadline<=clock_timestamp()
                  and (v.customer=? or (v.shop=? and (v.staff=? or v.chair=?)
                       and v.starts<? and v.released>?))
            )
            update gg_visits root set state='EXPIRED',actor=null,reason='Deadline elapsed'
            from affected
            where root.id=affected.root_id and root.group_id is null
              and root.state in ('REQUESTED','PAY') and root.deadline<=clock_timestamp()
            """,
            customer,
            pick.shop(),
            pick.staff(),
            pick.chair(),
            Timestamp.from(quote.release()),
            Timestamp.from(pick.start())
        );
    }

    @PostMapping("/reception/{shop}/{staff}/{allowed}")
    public void reception(@PathVariable long shop, @PathVariable long staff, @PathVariable boolean allowed) {
        a.lock(shop);
        SalonAccess.changed(
            a.db.update(
                "update shop_staff t set reception=? where shop_id=? and id=? and status='ACTIVE' and exists(select 1 from users u where u.id=t.user_id and u.role='STAFF' and u.account_status='ACTIVE')",
                allowed,
                shop,
                staff
            )
        );
    }

    private void receptionAccess(long shop) {
        if (
            !a.exists(
                "select 1 from shop_staff t join users u on u.id=t.user_id where t.shop_id=? and t.reception and t.status='ACTIVE' and u.id=? and u.role='STAFF' and u.account_status='ACTIVE'",
                shop,
                a.actor()
            )
        ) a.owner(shop);
    }

    @GetMapping("/walk-menu/{shop}")
    public Object walkMenu(@PathVariable long shop) {
        receptionAccess(shop);
        if (!a.exists("select 1 from shops where id=? and allow_walk", shop)) return List.of();
        return a.db.queryForList(
            "select t.id staff,t.display_name barber,x.id service,x.name treatment,c.id chair,c.number seat from staff_services f join shop_staff t on t.id=f.staff_id join shop_services x on x.id=f.service_id join shop_chairs c on c.shop_id=f.shop_id where f.shop_id=? and f.active and t.bookable and t.status='ACTIVE' and x.status='ACTIVE' and c.status='ACTIVE' order by x.name,t.display_name,c.number",
            shop
        );
    }

    @GetMapping("/menu")
    public Object menu(@RequestParam String slug) {
        a.customer();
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

    @Autowired
    void setPlatformSettings(PlatformBookingSettings platformSettings) {
        this.platformSettings = platformSettings;
    }

    private PlatformBookingSettings.Snapshot bookingSettings() {
        // Direct unit fixtures do not wire Spring. Production always injects the DB-backed service.
        return platformSettings == null ? new PlatformBookingSettings.Snapshot(1, 10, 10)
            : platformSettings.current();
    }

    @Value("${app.request-limits.max-visit-page:1000}")
    int maxVisitPage = 1000;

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
    public List<CustomerQuote> slots(@RequestBody Search search) {
        SlotTrace.controllerEntered();
        long customer=SlotTrace.query("customer_auth", a::customer);
        var available=SlotTrace.time("allocation", () -> availability.find(search.pick, search.date, customer, null, false));
        if (available.isEmpty()) return List.of();
        var eligibility="WALK_IN".equals(available.getFirst().pricing().paymentMode())
            ? null : SlotTrace.time("eligibility", () -> pricing.introductoryEligibilityPreview(search.pick.shop(),customer));
        return SlotTrace.time("quote_mapping", () -> available.stream()
            .map(q->CustomerQuote.from(promote(q,customer,eligibility))).toList());
    }

    @PostMapping("/quote")
    public CustomerQuote customerQuote(@RequestBody Pick p) {
        return CustomerQuote.from(quote(p));
    }

    Quote quote(Pick p) {
        long customer=a.customer();
        return promote(availability.quote(p, customer, null, false),customer);
    }

    private Quote promote(Quote q,long customer) {
        return promote(q,customer,null);
    }

    private Quote promote(Quote q,long customer,PricingService.IntroductoryEligibility eligibility) {
        var b=eligibility==null
            ? pricing.introductoryWaivers(q.pick().shop(),customer,q.pricing())
            : pricing.introductoryWaivers(q.pricing(),eligibility);
        var offer=offers.quote(q.pick().offerCode(),customer,b);
        var salonOffer=salonOffers.quote(q.pick().salonOfferCode(),q.pick().shop(),customer,q.pick().services(),q.pick().start(),offer.pricing());
        b=salonOffer.pricing();
        return new Quote(q.pick(),b.serviceAmount(),b.onlineAmount(),q.completion(),q.release(),q.barber(),q.seat(),
            q.items(),q.additional(),b.salonAmount(),b,offer.campaign(),offer.savingsPaise(),salonOffer.offerId(),salonOffer.savingsPaise());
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

    private void savePricingSnapshot(UUID id, PricingEngine.Breakdown p, boolean lock) {
        a.db.update(
            """
            update gg_visits set price=?,token=?,pricing_policy_id=?,pricing_policy_revision=?,pricing_model=?,
                payment_mode=?,service_amount_paise=?,customer_fee_paise=?,commission_paise=?,platform_revenue_paise=?,
                platform_charge_paise=?,customer_total_paise=?,salon_amount_paise=?,pricing_customer_allocation_bps=?,
                pricing_commission_rate_bps=?,pricing_commission_minimum_paise=?,pricing_combined_minimum_paise=?,
                pricing_minimum_service_paise=?,pricing_locked=?,pricing_customer_fee_waived=?,
                pricing_salon_commission_waived=?
            where id=? and not pricing_locked
            """,
            p.serviceAmount(),
            p.onlineAmount(),
            p.policyId(),
            p.policyRevision(),
            p.model().name(),
            p.paymentMode(),
            p.serviceAmountPaise(),
            p.customerFeePaise(),
            p.commissionPaise(),
            p.platformRevenuePaise(),
            p.platformChargePaise(),
            p.customerTotalPaise(),
            p.salonAmountPaise(),
            p.customerAllocationBps(),
            p.commissionRateBps(),
            p.commissionMinimumPaise(),
            p.combinedMinimumPaise(),
            p.minimumServicePaise(),
            lock,
            p.customerFeeWaived(),
            p.salonCommissionWaived(),
            id
        );
    }

    @PostMapping
    public Object hold(@RequestBody Hold h) {
        return hold(h, false);
    }

    private Object hold(Hold h, boolean deferPricingLock) {
        long user = a.customer();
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
        require(
            a.db.queryForObject(
                "select count(*) from visit_history h join gg_visits g on h.visit=g.id where g.customer=? and h.prior is null and h.recorded>now()-interval '1 hour'",
                Integer.class,
                user
            ) < 12
        );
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
        expireBlockingHolds(user, r);
        require(!a.exists("select 1 from gg_visits where customer=? and state in ('PAY','REQUESTED')", user));
        a.db.update(
            """
            insert into gg_visits(id,customer,shop,staff,chair,service,starts,finishes,released,price,token,notes,state,actor,fingerprint,additional,deadline,pricing_locked)
            values(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,least(?::timestamptz,clock_timestamp()+? * interval '1 minute'),false)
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
            instant ? (r.token()==0 ? "CONFIRMED" : "PAY") : "REQUESTED",
            user,
            hash(h),
            r.additional(),
            Timestamp.from(p.start()),
            instant ? bookingSettings().paymentMinutes() : bookingSettings().approvalMinutes()
        );
        snapshot(h.id(), r);
        offers.reserve(r.offerCampaignId(),user,h.id(),r.offerSavingsPaise());
        salonOffers.reserve(r.salonOfferId(),user,h.id(),r.salonOfferSavingsPaise());
        savePricingSnapshot(h.id(), r.pricing(), !deferPricingLock);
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
        a.one("select id from shops where id=? and status='ACTIVE' for update", shop);
        receptionAccess(shop);
        if (
            a.exists("select 1 from gg_visits where id=? and shop=? and fingerprint=?", w.id, shop, hash(w))
        ) return Map.of("id", w.id);
        // The salon row is locked above. Check only new walk-ins, after idempotent replay.
        require(a.exists("select 1 from shops where id=? and allow_walk", shop));
        var q = availability.quote(w.pick, 0, null, true);
        expireBlockingHolds(null, q);
        var p = q.pick();
        a.db.update(
            "insert into gg_visits(id,shop,staff,chair,service,starts,finishes,released,price,token,notes,state,deadline,actor,guest,phone,method,source,fingerprint,pricing_locked) values(?,?,?,?,?,?,?,?,?,0,'','CONFIRMED',?,?,?,?,?,?,?,false)",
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
        savePricingSnapshot(w.id, q.pricing(), true);
        return Map.of("id", w.id, "quote", q);
    }

    record Guest(String name, List<Long> services) {}

    record Group(Hold primary, List<Guest> guests, boolean parallel, String signature) {}

    @PostMapping("/group")
    public Object group(@RequestBody Group g) {
        var h = g.primary;
        require(h != null && g.guests != null && !g.guests.isEmpty() && g.guests.size() <= 5);
        long user = a.customer();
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
        hold(h, true);
        require(a.exists("select 1 from shops where id=? and allow_group", h.pick.shop()));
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
            expireBlockingHolds(null, q);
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
            return Map.of("total", total, "signature", signature, "guests", quotes.stream().map(CustomerQuote::from).toList());
        }
        require(signature.equals(g.signature));
        savePricingSnapshot(h.id(), pricing.introductoryWaivers(shop,user,pricing.calculate(shop, total, false)), true);
        a.db.update("update gg_visits set fingerprint=? where id=?", fingerprint, h.id);
        return Map.of("id", h.id);
    }

    public Object list(boolean owner, boolean staff) {
        return list(owner, staff, null);
    }

    public Object list(boolean owner, boolean staff, UUID visit) {
        return list(owner, staff, visit, 0, "", "", null);
    }

    @GetMapping
    public Object list(
        @RequestParam(defaultValue = "false") boolean owner,
        @RequestParam(defaultValue = "false") boolean staff,
        @RequestParam(required = false) UUID visit,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "") String search,
        @RequestParam(defaultValue = "") String status,
        @RequestParam(required = false) LocalDate day
    ) {
        if (page < 0 || page > maxVisitPage) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Page out of range");
        require(search.length() <= 150);
        long id = owner || staff ? a.actor() : a.customer();
        String scope = staff
            ? "t.user_id=? and t.status='ACTIVE' and exists(select 1 from users where id=t.user_id and account_status='ACTIVE')"
            : owner
              ? "s.owner_user_id=? and exists(select 1 from users where id=s.owner_user_id and role='OWNER' and account_status='ACTIVE')"
              : "coalesce(v.customer,(select g.customer from gg_visits g where g.id=v.group_id))=?";
        String financialColumns = owner || staff
            ? "v.pricing_model,v.payment_mode,v.pricing_policy_revision,v.service_amount_paise,v.customer_fee_paise,"
                + "v.commission_paise,v.platform_revenue_paise,v.platform_charge_paise,v.customer_total_paise,v.salon_amount_paise,"
            : "v.payment_mode,v.service_amount_paise,v.customer_fee_paise,"
                + "v.platform_charge_paise,v.customer_total_paise,"
                + "case when v.payment_mode='SPLIT' then v.salon_amount_paise else 0 end salon_amount_paise,";
        var rows = a.db.queryForList(
            """
                       select * from (select s.grace_minutes,v.id,split_part(trim(profile.full_name),' ',1) customer_name,(select string_agg(to_char(n.created at time zone 'Asia/Kolkata','DD Mon HH24:MI')||' '||n.event,' → ' order by n.id) from visit_notifications n where n.visit=v.id) timeline,
            (select status from visit_attempts where visit=v.id order by updated desc limit 1) payment_status,v.source,v.method,v.group_id,v.guest,exists(select 1 from gg_visits g where g.group_id=v.id) grouped,(select status from visit_refunds where visit=v.id order by updated desc limit 1) refund,v.reason,v.proposed,v.estimate,v.additional,s.slug,v.shop,v.staff,
            case when v.state='DONE' and v.source='ONLINE' and v.group_id is null then
              (select string_agg(i.service::text,',' order by i.position) from visit_items i where i.visit=v.id)
            end repeat_services,s.name salon,t.display_name barber,(select string_agg(i.name,', ' order by position) from visit_items i where i.visit=v.id) treatment,c.number seat,v.price,v.token,v.notes,
                       """ + financialColumns + """
                       v.starts,v.finishes,v.deadline,v.payment is not null paid,v.gateway_order is not null ordered,
                       case when v.state in ('PAY','REQUESTED') and v.deadline<=clock_timestamp() then 'EXPIRED' else v.state end state
                       from gg_visits v left join user_profiles profile on profile.user_id=v.customer join shops s on s.id=v.shop join shop_staff t on t.id=v.staff
                       join shop_services x on x.id=v.service join shop_chairs c on c.id=v.chair where
                       """ +
                scope +
                """
                  and (?::uuid is null or v.id=?)) scoped
                  where (?::date is null or (starts at time zone 'Asia/Kolkata')::date=?)
                    and case ? when '' then true when 'Upcoming' then finishes>=now()
                        when 'Past' then finishes<now() else state=? end
                    and strpos(lower(concat_ws(' ',id,guest,salon,barber,treatment,'chair '||seat)),lower(?))>0
                  order by (finishes>=now()) desc,
                    case when finishes>=now() then starts end asc, starts desc, id
                  limit 51 offset ?
                """,
            id, visit, visit, day, day, status, status, search.strip(), page * 50L
        );
        boolean more = rows.size() > 50;
        if (more) rows.removeLast();
        for (var row : rows)
            for (String k : List.of("starts", "finishes", "deadline"))
                row.put(k, ((Timestamp) row.get(k)).toInstant().toString());
        return Map.of(
            "rows",
            rows,
            "hasMore", more,
            "queueScope",
            hash("actor-" + id),
            "delegates",
            owner
                ? a.db.queryForList(
                      "select t.shop_id,t.id,t.display_name,t.reception from shop_staff t join shops s on s.id=t.shop_id join users u on u.id=t.user_id where s.owner_user_id=? and t.status='ACTIVE' and u.role='STAFF' and u.account_status='ACTIVE'",
                      id
                  )
                : List.of(),
            "reception",
            staff
                ? a.db.queryForList(
                      "select s.id,s.name from shop_staff t join shops s on s.id=t.shop_id join users u on u.id=t.user_id where t.user_id=? and t.status='ACTIVE' and t.reception and u.role='STAFF' and u.account_status='ACTIVE' and s.status='ACTIVE'",
                      id
                  )
                : List.of(),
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

    record Decision(String reason, Instant time, String otp) {
        Decision(String reason, Instant time) { this(reason, time, null); }
    }

    record ReassignRequest(@jakarta.validation.constraints.Positive long staffId) {}

    @PostMapping("/{id}/reassign")
    @Transactional
    Map<String,Object> reassign(@PathVariable UUID id,@RequestBody @jakarta.validation.Valid ReassignRequest input) {
        var v=a.one("select * from gg_visits where id=? for update",id);
        long shop=((Number)v.get("shop")).longValue();
        a.owner(shop);
        Instant now=Instant.now();
        Instant start=((Timestamp)v.get("starts")).toInstant();
        if(!Set.of("CONFIRMED","REQUESTED").contains(v.get("state")) || !start.isAfter(now) ||
            ("REQUESTED".equals(v.get("state")) && !((Timestamp)v.get("deadline")).toInstant().isAfter(now)))
            throw new com.gullygroom.common.exception.ConflictException("Only upcoming active bookings can be reassigned.");
        if(!a.exists("select 1 from shop_staff where shop_id=? and id=? and status='ACTIVE' and bookable",shop,input.staffId()))
            throw new com.gullygroom.common.exception.ResourceNotFoundException("Staff member unavailable.");
        var services=a.db.queryForList("select service from visit_items where visit=? order by position",Long.class,id);
        var quote=availability.quote(new Pick(shop,input.staffId(),0,services,Mode.SPECIFIC,start),a.actor(),id,false);
        if(quote.price().compareTo((BigDecimal)v.get("price"))!=0 || !Duration.between(start,((Timestamp)v.get("released")).toInstant()).equals(Duration.between(start,quote.release())))
            throw new com.gullygroom.common.exception.ConflictException("The existing booking terms cannot be preserved with this staff member.");
        a.db.update("update gg_visits set staff=?,chair=?,actor=?,reason='Owner reassigned staff' where id=?",input.staffId(),quote.pick().chair(),a.actor(),id);
        return Map.of("id",id,"staffId",input.staffId(),"state",v.get("state"));
    }

    @GetMapping("/{id}/receipt")
    Map<String,Object> receipt(@PathVariable UUID id) {
        long actor=a.actor();
        var visit=a.one("select v.id,v.customer,v.shop,v.staff,v.state,v.starts,v.finishes,v.price,v.payment_mode,v.payment,v.customer_fee_paise,v.commission_paise,v.salon_amount_paise,s.name shop_name,p.full_name customer_name from gg_visits v join shops s on s.id=v.shop left join user_profiles p on p.user_id=v.customer where v.id=?",id);
        long shop=((Number)visit.get("shop")).longValue();
        boolean allowed=Objects.equals(visit.get("customer"),actor) || a.exists("select 1 from shops where id=? and owner_user_id=?",shop,actor) || a.exists("select 1 from shop_staff where shop_id=? and id=? and user_id=? and status='ACTIVE'",shop,visit.get("staff"),actor);
        if(!allowed) throw new org.springframework.security.access.AccessDeniedException("Receipt unavailable.");
        return Map.of("visit",visit,"items",a.db.queryForList("select name,price,duration,buffer from visit_items where visit=? order by position",id));
    }

    @PostMapping("/{id}/{action}")
    public Object action(
        @PathVariable UUID id,
        @PathVariable String action,
        @RequestBody(required = false) Decision body
    ) {
        return actions.apply(id, action, body, bookingSettings().paymentMinutes());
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
