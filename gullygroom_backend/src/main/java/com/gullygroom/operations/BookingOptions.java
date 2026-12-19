package com.gullygroom.operations;

import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/visits")
class BookingOptions {

    private final SalonAccess access;

    BookingOptions(SalonAccess access) {
        this.access = access;
    }

    record Options(List<Map<String, Object>> offers, List<String> missing) {}

    @GetMapping("/options")
    public Options options(@RequestParam String slug) {
        access.customer();
        var ids = access.db.queryForList(
            "select id from shops where slug=? and status='ACTIVE'",
            Long.class,
            slug
        );
        return ids.isEmpty()
            ? new Options(List.of(), List.of("Salon temporarily unavailable."))
            : load(ids.getFirst());
    }

    @GetMapping("/readiness/{shop}")
    public List<String> readiness(@PathVariable long shop) {
        access.owner(shop);
        return load(shop).missing;
    }

    private Options load(long shop) {
        var flags = access.one(
            """
            select s.status='ACTIVE' active,
            exists(select from shop_services where shop_id=s.id and status='ACTIVE') services,
            exists(select from shop_staff where shop_id=s.id and status='ACTIVE' and bookable) team,
            exists(select from shop_chairs where shop_id=s.id and status='ACTIVE') chairs,
            exists(select from shop_business_hours h join shop_business_intervals i on i.business_hour_id=h.id where h.shop_id=s.id and not h.closed) hours,
            exists(select from staff_services f join shop_staff t on t.id=f.staff_id join shop_services x on x.id=f.service_id where f.shop_id=s.id and f.active and t.status='ACTIVE' and t.bookable and x.status='ACTIVE') assigned
            from shops s where id=?
            """,
            shop
        );
        var missing = new ArrayList<String>();
        if (!Boolean.TRUE.equals(flags.get("active"))) missing.add("Salon temporarily unavailable.");
        if (!Boolean.TRUE.equals(flags.get("services"))) missing.add("No active services configured.");
        if (!Boolean.TRUE.equals(flags.get("team"))) missing.add("No active bookable barber.");
        if (!Boolean.TRUE.equals(flags.get("chairs"))) missing.add("No active chair available.");
        if (!Boolean.TRUE.equals(flags.get("hours"))) missing.add("Opening hours are missing.");
        if (!Boolean.TRUE.equals(flags.get("assigned"))) missing.add(
            "No eligible barber assigned to active services."
        );
        var offers = access.db.queryForList(
            """
            select s.id shop,s.name salon,s.instant_booking instant,t.id staff,t.display_name barber,
            x.id service,x.name treatment,coalesce(f.custom_price,x.price) price,coalesce(f.custom_duration,x.duration) duration,x.buffer
            from shops s join staff_services f on f.shop_id=s.id and f.active
            join shop_staff t on t.id=f.staff_id and t.status='ACTIVE' and t.bookable
            join shop_services x on x.id=f.service_id and x.status='ACTIVE'
            where s.id=? and exists(select from staff_windows w where w.staff_id=t.id and w.kind='SHIFT' and (w.work_date is null or w.work_date>=current_date))
            order by x.display_order,x.name,t.display_name,t.id
            """,
            shop
        );
        if (offers.isEmpty() && Boolean.TRUE.equals(flags.get("assigned"))) missing.add(
            "Assigned barbers have no scheduled shifts."
        );
        return new Options(missing.isEmpty() ? offers : List.of(), missing);
    }
}
