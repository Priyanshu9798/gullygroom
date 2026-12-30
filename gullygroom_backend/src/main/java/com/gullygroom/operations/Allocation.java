package com.gullygroom.operations;

import com.gullygroom.common.exception.ConflictException;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
class Allocation {

    enum Mode {
        SPECIFIC,
        AUTO,
        FASTEST,
        ANY,
    }

    record Pick(long shop, long staff, long chair, List<Long> services, Mode mode, Instant start, String offerCode, String salonOfferCode) {
        Pick(long shop,long staff,long chair,List<Long> services,Mode mode,Instant start,String offerCode) {
            this(shop,staff,chair,services,mode,start,offerCode,null);
        }
        Pick(long shop,long staff,long chair,List<Long> services,Mode mode,Instant start) {
            this(shop,staff,chair,services,mode,start,null,null);
        }
    }

    record Quote(
        Pick pick,
        BigDecimal price,
        int token,
        Instant completion,
        Instant release,
        String barber,
        int seat,
        List<AssignmentService.Offer> items,
        boolean additional,
        BigDecimal atSalon,
        PricingEngine.Breakdown pricing,
        long offerCampaignId,
        long offerSavingsPaise,
        long salonOfferId,
        long salonOfferSavingsPaise
    ) {
        Quote(Pick pick,BigDecimal price,int token,Instant completion,Instant release,String barber,int seat,
              List<AssignmentService.Offer> items,boolean additional,BigDecimal atSalon,PricingEngine.Breakdown pricing,
              long offerCampaignId,long offerSavingsPaise) {
            this(pick,price,token,completion,release,barber,seat,items,additional,atSalon,pricing,offerCampaignId,offerSavingsPaise,0,0);
        }
        Quote(Pick pick,BigDecimal price,int token,Instant completion,Instant release,String barber,int seat,
              List<AssignmentService.Offer> items,boolean additional,BigDecimal atSalon,PricingEngine.Breakdown pricing) {
            this(pick,price,token,completion,release,barber,seat,items,additional,atSalon,pricing,0,0,0,0);
        }
    }

    record Candidate(
        long staff,
        long chair,
        int seat,
        String barber,
        List<AssignmentService.Offer> items,
        int minutes,
        int buffer,
        BigDecimal price
    ) {}

    record Block(Long staff, Long chair, Instant start, Instant end) {}

    final SalonAccess a;
    final ScheduleService schedule;
    final AssignmentService assignments;
    final PricingService pricing;
    final Clock clock;

    @Value("${BOOKING_FEE_ADDITIONAL:false}")
    boolean additional;

    Allocation(
        SalonAccess a,
        ScheduleService schedule,
        AssignmentService assignments,
        PricingService pricing,
        Clock clock
    ) {
        this.a = a;
        this.schedule = schedule;
        this.assignments = assignments;
        this.pricing = pricing;
        this.clock = clock;
    }

    static void check(boolean ok) {
        if (!ok) throw new ConflictException(
            "Booking unavailable. Refresh dates, services and availability."
        );
    }

    static boolean overlaps(Instant from, Instant to, Instant start, Instant end) {
        return from.isBefore(end) && to.isAfter(start);
    }

    private record SlotContext(Map<String,Object> settings, PricingEngine.Policy policy, ZoneId zone) {}

    private SlotContext slotContext(long shop) {
        var row=SlotTrace.query("slot_context", () -> a.one("""
            select s.*,coalesce((select timezone from shop_addresses where shop_id=s.id),'Asia/Kolkata') effective_timezone,
              p.id p_id,p.shop_id p_shop_id,p.revision p_revision,p.model p_model,
              p.payment_mode p_payment_mode,p.customer_fee_paise p_customer_fee_paise,
              p.commission_minimum_paise p_commission_minimum_paise,p.commission_rate_bps p_commission_rate_bps,
              p.combined_minimum_paise p_combined_minimum_paise,p.customer_allocation_bps p_customer_allocation_bps,
              p.minimum_service_paise p_minimum_service_paise
            from shops s cross join lateral (
              select * from pricing_policies where shop_id=s.id or shop_id is null
              order by (shop_id is not null) desc limit 1 for share
            ) p where s.id=? and s.status='ACTIVE'
            """,shop));
        ZoneId zone;
        try { zone=ZoneId.of((String)row.get("effective_timezone")); }
        catch (DateTimeException invalid) { throw new com.gullygroom.common.exception.BusinessRuleException("Invalid salon timezone."); }
        var policy=PricingService.policy(((Number)row.get("p_id")).longValue(),
            row.get("p_shop_id")==null?null:((Number)row.get("p_shop_id")).longValue(),
            ((Number)row.get("p_revision")).longValue(),(String)row.get("p_model"),
            (String)row.get("p_payment_mode"),((Number)row.get("p_customer_fee_paise")).longValue(),
            ((Number)row.get("p_commission_minimum_paise")).longValue(),
            ((Number)row.get("p_commission_rate_bps")).intValue(),
            ((Number)row.get("p_combined_minimum_paise")).longValue(),
            ((Number)row.get("p_customer_allocation_bps")).intValue(),
            ((Number)row.get("p_minimum_service_paise")).longValue());
        return new SlotContext(row,policy,zone);
    }

    private record SlotInventory(List<Map<String,Object>> chairs,Map<Long,Map<Long,AssignmentService.Offer>> offers) {}

    private SlotInventory slotInventory(Pick p,Instant day,Instant end) {
        String ids="{"+String.join(",",p.services().stream().map(String::valueOf).toList())+"}";
        var rows=SlotTrace.query("staff_inventory", () -> a.db.queryForList("""
            select t.id,t.display_name,c.id chair,c.number,
              o.service_id,o.service_name,o.price,o.duration,o.buffer,o.custom_price,o.custom_duration
            from shop_staff t join shop_chairs c on c.shop_id=t.shop_id and c.status='ACTIVE'
            left join lateral (
              select m.service_id,s.name service_name,s.price,s.duration,s.buffer,m.custom_price,m.custom_duration,
                s.display_order
              from staff_services m join shop_services s on s.id=m.service_id and s.shop_id=m.shop_id
              where m.shop_id=t.shop_id and m.staff_id=t.id and m.active and s.status='ACTIVE'
                and m.service_id=any(?::bigint[])
                and exists(select 1 from staff_windows w where w.staff_id=t.id and w.kind='SHIFT')
            ) o on true
            where t.shop_id=? and t.status='ACTIVE' and t.bookable
              and (?=0 or t.id=?) and (?=0 or c.id=?)
            order by case when ? then (select count(*) from gg_visits v where v.staff=t.id
              and v.starts>=? and v.starts<? and state not in ('EXPIRED','DECLINED','CANCELLED')) end,
              t.id,c.number,o.display_order,o.service_name
            """,ids,p.shop(),p.staff(),p.staff(),p.chair(),p.chair(),p.mode()==Mode.AUTO,
            Timestamp.from(day),Timestamp.from(end)));
        var chairs=new ArrayList<Map<String,Object>>();
        var offers=new HashMap<Long,Map<Long,AssignmentService.Offer>>();
        var seen=new HashSet<Long>();
        for(var row:rows) {
            long chair=((Number)row.get("chair")).longValue();
            if(seen.add(chair)) chairs.add(row);
            if(row.get("service_id")!=null) {
                long staff=((Number)row.get("id")).longValue();
                long service=((Number)row.get("service_id")).longValue();
                offers.computeIfAbsent(staff,ignored->new HashMap<>()).putIfAbsent(service,
                    new AssignmentService.Offer(staff,service,(String)row.get("service_name"),
                        ServiceTerms.resolve((BigDecimal)row.get("price"),((Number)row.get("duration")).intValue(),
                            ((Number)row.get("buffer")).intValue(),(BigDecimal)row.get("custom_price"),
                            row.get("custom_duration")==null?null:((Number)row.get("custom_duration")).intValue())));
            }
        }
        return new SlotInventory(chairs,offers);
    }

    Quote quote(Pick p, long user, UUID ignore, boolean walk) {
        check(p != null && p.start() != null);
        return find(p, p.start().atZone(schedule.zone(p.shop())).toLocalDate(), user, ignore, walk)
            .stream()
            .findFirst()
            .orElseThrow(() -> new ConflictException("No matching slot. Refresh availability."));
    }

    List<Quote> find(Pick p, LocalDate date, long user, UUID ignore, boolean walk) {
        check(
            p != null &&
                date != null &&
                p.mode != null &&
                p.services != null &&
                !p.services.isEmpty() &&
                p.services.size() <= 10 &&
                p.services.stream().noneMatch(Objects::isNull) &&
                new HashSet<>(p.services).size() == p.services.size() &&
                (p.mode != Mode.SPECIFIC || p.staff > 0)
        );
        long shop = p.shop;
        var context=SlotTrace.active()?slotContext(shop):null;
        var settings = context==null?SlotTrace.query("shop", () -> a.one("select * from shops where id=? and status='ACTIVE'", shop)):context.settings();
        var policy = context==null?SlotTrace.query("pricing_policy", () -> pricing.effective(shop)):context.policy();
        // The walk flag also serves group guests: it skips the individual lead time
        // and token, not the salon's walk-in policy.
        var zone = context==null?SlotTrace.query("timezone", () -> schedule.zone(shop)):context.zone();
        var now = clock.instant();
        int step = (int) settings.get("slot_minutes");
        var earliest = now.plusSeconds(walk ? 0 : 60L * (int) settings.get("notice_minutes"));
        var latest = now
            .atZone(zone)
            .plusDays((int) settings.get("advance_days"))
            .toInstant();
        var day = date.atStartOfDay(zone).toInstant();
        var end = date.plusDays(1).atStartOfDay(zone).toInstant();
        check(day.isBefore(latest) && end.isAfter(now));
        var hours = SlotTrace.time("business_hours", () -> schedule.hours(shop, date.getDayOfWeek().getValue(), date));
        var candidates = new ArrayList<Candidate>();
        var inventory=SlotTrace.active()?slotInventory(p,day,end):null;
        var chairRows=inventory==null?SlotTrace.query("staff_chairs", () -> a.db.queryForList(
            """
            select t.id,t.display_name,c.id chair,c.number
            from shop_staff t join shop_chairs c on c.shop_id=t.shop_id and c.status='ACTIVE'
            where t.shop_id=? and t.status='ACTIVE' and t.bookable and (?=0 or t.id=?) and (?=0 or c.id=?)
            order by case when ? then (select count(*) from gg_visits v where v.staff=t.id and v.starts>=? and v.starts<? and state not in ('EXPIRED','DECLINED','CANCELLED')) end,t.id,c.number
            """,
            shop,
            p.staff,
            p.staff,
            p.chair,
            p.chair,
            p.mode == Mode.AUTO,
            Timestamp.from(day),
            Timestamp.from(end)
        )):inventory.chairs();
        for (var row : chairRows) {
            long staff = (long) row.get("id");
            var items = new ArrayList<AssignmentService.Offer>();
            int minutes = 0,
                buffer = 0;
            BigDecimal price = BigDecimal.ZERO;
            for (long id : p.services) {
                var offer=inventory==null?SlotTrace.query("staff_services", () -> assignments.offers(shop, staff, id))
                    .stream().findFirst().orElse(null):inventory.offers().getOrDefault(staff,Map.of()).get(id);
                if (offer==null) break;
                items.add(offer);
                minutes += offer.terms().duration();
                buffer += offer.terms().buffer();
                price = price.add(offer.terms().price());
            }
            if (
                items.size() != p.services.size() ||
                price.compareTo(BigDecimal.ZERO) <= 0 ||
                (!walk && price.movePointRight(2).compareTo(BigDecimal.valueOf(policy.minimumServicePaise())) < 0)
            ) continue;
            candidates.add(
                new Candidate(
                    staff,
                    (long) row.get("chair"),
                    (int) row.get("number"),
                    (String) row.get("display_name"),
                    items,
                    minutes,
                    buffer,
                    price
                )
            );
        }
        var staffIds = new LinkedHashSet<Long>();
        for (var candidate : candidates) staffIds.add(candidate.staff());
        var windows = SlotTrace.time("staff_schedule", () -> schedule.windowsForDate(shop, staffIds, date));
        if (p.mode == Mode.FASTEST) candidates.sort(Comparator.comparingInt(Candidate::minutes));
        record Busy(Block block,boolean personal) {}
        var busy = SlotTrace.query("busy_ranges", () -> a.db.query(
            """
            select v.staff,v.chair,v.starts,timing.effective_release,false personal
            from gg_visits v
            cross join lateral (
                select greatest(v.released,v.estimate+(v.released-v.finishes)) as effective_release
            ) timing
            where v.shop=? and v.id is distinct from ?::uuid and v.starts<? and timing.effective_release>? and
            (v.state in ('CONFIRMED','CHECKED_IN','IN_PROGRESS','DONE') or v.state in ('PAY','REQUESTED') and v.deadline>clock_timestamp())
            union all select staff_id,null,starts,ends,false from staff_leaves where shop_id=? and status='APPROVED' and starts<? and ends>?
            union all select null,chair_id,starts,ends,false from chair_unavailability where shop_id=? and cancelled_at is null and starts<? and ends>?
            union all select null,null,starts,finishes,true from gg_visits
              where customer=? and id is distinct from ?::uuid and starts<? and finishes>?
              and (state in ('CONFIRMED','CHECKED_IN','IN_PROGRESS','DONE')
                or state in ('PAY','REQUESTED') and deadline>clock_timestamp())
            """,
            (rs, i) ->
                new Busy(new Block(
                    (Long) rs.getObject(1),
                    (Long) rs.getObject(2),
                    rs.getTimestamp(3).toInstant(),
                    rs.getTimestamp(4).toInstant()
                ),rs.getBoolean(5)),
            shop,
            ignore,
            Timestamp.from(end),
            Timestamp.from(day),
            shop,
            Timestamp.from(end),
            Timestamp.from(day),
            shop,
            Timestamp.from(end),
            Timestamp.from(day),
            user,
            ignore,
            Timestamp.from(end),
            Timestamp.from(day)
        ));
        var blocks = busy.stream().filter(x -> !x.personal()).map(Busy::block).toList();
        var personal = busy.stream().filter(Busy::personal).map(Busy::block).toList();
        var result = new ArrayList<Quote>();
        for (Instant start = day; start.isBefore(end); start = start.plusSeconds(step * 60L)) {
            if (
                start.isBefore(earliest) ||
                start.isAfter(latest) ||
                (p.start != null && !start.equals(p.start))
            ) continue;
            final Instant at = start;
            for (var c : candidates) {
                var finish = at.plusSeconds(c.minutes * 60L);
                var release = finish.plusSeconds(Math.max(c.buffer, (int) settings.get("cleanup_floor")) * 60L);
                var from = at.atZone(zone).toLocalTime();
                var to = release.atZone(zone).toLocalTime();
                var shifts = windows.getOrDefault(c.staff, List.of());
                if (
                    !release.isBefore(end) ||
                    hours.stream().noneMatch(w -> w.contains(from, to)) ||
                    shifts.stream().noneMatch(w -> w.kind().equals("SHIFT") && w.contains(from, to)) ||
                    shifts.stream().anyMatch(w -> w.kind().equals("BREAK") && w.overlaps(from, to)) ||
                    blocks
                        .stream()
                        .anyMatch(
                            x ->
                                (Objects.equals(x.staff, c.staff) || Objects.equals(x.chair, c.chair)) &&
                                overlaps(at, release, x.start, x.end)
                        ) ||
                    personal.stream().anyMatch(x -> overlaps(at, finish, x.start, x.end))
                ) continue;
                PricingEngine.Breakdown breakdown = pricing.calculate(policy, c.price(), walk);
                int token = breakdown.onlineAmount();
                BigDecimal salonBalance = walk || "SPLIT".equals(breakdown.paymentMode())
                    ? breakdown.salonAmount()
                    : BigDecimal.ZERO;
                result.add(
                    new Quote(
                        new Pick(shop, c.staff, c.chair, p.services, p.mode, at, p.offerCode(), p.salonOfferCode()),
                        c.price,
                        token,
                        finish,
                        release,
                        c.barber,
                        c.seat,
                        c.items,
                        additional,
                        salonBalance,
                        breakdown
                    )
                );
                break;
            }
        }
        if (p.mode == Mode.FASTEST) result.sort(Comparator.comparing(Quote::completion));
        return result;
    }
}
