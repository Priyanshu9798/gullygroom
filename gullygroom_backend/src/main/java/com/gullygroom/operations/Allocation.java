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
        var settings = SlotTrace.query("shop", () -> a.one("select * from shops where id=? and status='ACTIVE'", shop));
        var policy = SlotTrace.query("pricing_policy", () -> pricing.effective(shop));
        // The walk flag also serves group guests: it skips the individual lead time
        // and token, not the salon's walk-in policy.
        var zone = SlotTrace.query("timezone", () -> schedule.zone(shop));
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
        for (var row : SlotTrace.query("staff_chairs", () -> a.db.queryForList(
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
        ))) {
            long staff = (long) row.get("id");
            var items = new ArrayList<AssignmentService.Offer>();
            int minutes = 0,
                buffer = 0;
            BigDecimal price = BigDecimal.ZERO;
            for (long id : p.services) {
                var offers = SlotTrace.query("staff_services", () -> assignments.offers(shop, staff, id));
                if (offers.isEmpty()) break;
                var offer = offers.getFirst();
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
        var blocks = SlotTrace.query("resource_blocks", () -> a.db.query(
            """
            select v.staff,v.chair,v.starts,timing.effective_release
            from gg_visits v
            cross join lateral (
                select greatest(v.released,v.estimate+(v.released-v.finishes)) as effective_release
            ) timing
            where v.shop=? and v.id is distinct from ?::uuid and v.starts<? and timing.effective_release>? and
            (v.state in ('CONFIRMED','CHECKED_IN','IN_PROGRESS','DONE') or v.state in ('PAY','REQUESTED') and v.deadline>clock_timestamp())
            union all select staff_id,null,starts,ends from staff_leaves where shop_id=? and status='APPROVED' and starts<? and ends>?
            union all select null,chair_id,starts,ends from chair_unavailability where shop_id=? and cancelled_at is null and starts<? and ends>?
            """,
            (rs, i) ->
                new Block(
                    (Long) rs.getObject(1),
                    (Long) rs.getObject(2),
                    rs.getTimestamp(3).toInstant(),
                    rs.getTimestamp(4).toInstant()
                ),
            shop,
            ignore,
            Timestamp.from(end),
            Timestamp.from(day),
            shop,
            Timestamp.from(end),
            Timestamp.from(day),
            shop,
            Timestamp.from(end),
            Timestamp.from(day)
        ));
        var personal = SlotTrace.query("customer_blocks", () -> a.db.query(
            "select starts,finishes from gg_visits where customer=? and id is distinct from ?::uuid and starts<? and finishes>? and (state in ('CONFIRMED','CHECKED_IN','IN_PROGRESS','DONE') or state in ('PAY','REQUESTED') and deadline>clock_timestamp())",
            (rs, i) -> new Block(null, null, rs.getTimestamp(1).toInstant(), rs.getTimestamp(2).toInstant()),
            user,
            ignore,
            Timestamp.from(end),
            Timestamp.from(day)
        ));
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
