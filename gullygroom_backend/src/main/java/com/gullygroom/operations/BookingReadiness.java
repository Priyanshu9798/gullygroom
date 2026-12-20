package com.gullygroom.operations;

import java.util.*;
import org.springframework.stereotype.Service;

@Service
class BookingReadiness {
    record Check(String code, boolean ready, String message, String target) {}
    record Unavailable(long service, String treatment, String code, String message) {}
    record Report(boolean published, boolean ready, boolean instant, boolean ownerProfile,
                  List<Check> checks, BookingOptions.Options options) {}

    private final SalonAccess access;

    BookingReadiness(SalonAccess access) {
        this.access = access;
    }

    Report inspect(long shop) {
        var flags = access.one(
            """
            select s.status='ACTIVE' active,s.instant_booking instant,
            exists(select from shop_staff where shop_id=s.id and user_id=s.owner_user_id and status<>'ARCHIVED') owner_profile,
            exists(select from shop_services where shop_id=s.id and status='ACTIVE') services,
            exists(select from shop_staff where shop_id=s.id and status='ACTIVE' and bookable) team,
            exists(select from shop_chairs where shop_id=s.id and status='ACTIVE') chairs,
            exists(select from shop_business_hours h join shop_business_intervals i on i.business_hour_id=h.id where h.shop_id=s.id and not h.closed) hours
            from shops s where id=?
            """,
            shop
        );
        var checks = new ArrayList<Check>();
        checks.add(new Check("PUBLICATION", (boolean) flags.get("active"), "Salon temporarily unavailable.", "approval"));
        checks.add(new Check("SERVICES", (boolean) flags.get("services"), "No active services configured.", "services"));
        checks.add(new Check("BOOKABLE_STAFF", (boolean) flags.get("team"), "No active bookable barber.", "staff"));
        checks.add(new Check("CHAIRS", (boolean) flags.get("chairs"), "No active chair available.", "chairs"));
        checks.add(new Check("HOURS", (boolean) flags.get("hours"), "Opening hours are missing.", "settings"));
        var catalog = access.db.queryForList(
            "select id,name from shop_services where shop_id=? and status='ACTIVE' order by display_order,name", shop);
        var assigned = new HashSet<Long>();
        var scheduled = new HashSet<Long>();
        var offers = access.db.queryForList(
            """
            select s.id shop,s.name salon,s.instant_booking instant,s.allow_group groups_enabled,t.id staff,t.display_name barber,round(b.mean,2) average,coalesce(b.votes,0) votes,
            x.id service,x.name treatment,coalesce(f.custom_price,x.price) price,
            coalesce(f.custom_duration,x.duration) duration,greatest(x.buffer,s.cleanup_floor) buffer,
            exists(select from staff_windows w
              left join shop_holidays d on d.shop_id=w.shop_id and w.work_date between d.start_date and d.end_date
              left join shop_business_hours h on h.shop_id=w.shop_id and h.day_of_week=w.weekday and not h.closed
              left join shop_business_intervals i on i.business_hour_id=h.id
              where w.shop_id=s.id and w.staff_id=t.id and w.kind='SHIFT'
              and (w.work_date is null or w.work_date >= (now() at time zone coalesce(a.timezone,'Asia/Kolkata'))::date)
              and (case when d.shop_id is not null then not d.closed else i.start_time is not null end)
              and least(w.ends,coalesce(d.special_close_time,i.end_time))
                  - greatest(w.starts,coalesce(d.special_open_time,i.start_time))
                  >= make_interval(mins => coalesce(f.custom_duration,x.duration)+greatest(x.buffer,s.cleanup_floor))) scheduled
            from shops s join staff_services f on f.shop_id=s.id and f.active
            left join shop_addresses a on a.shop_id=s.id
            join shop_staff t on t.shop_id=s.id and t.id=f.staff_id and t.status='ACTIVE' and t.bookable
            left join barber_scores b on b.performer=t.user_id
            join shop_services x on x.shop_id=s.id and x.id=f.service_id and x.status='ACTIVE'
            where s.id=? order by x.display_order,x.name,t.display_name,t.id
            """, shop);
        offers.removeIf(row -> {
            long id = (long) row.get("service");
            assigned.add(id);
            if (!Boolean.TRUE.equals(row.remove("scheduled"))) return true;
            scheduled.add(id);
            return false;
        });
        checks.add(new Check("ASSIGNMENTS", !assigned.isEmpty(), "No eligible barber assigned to active services.", "assignments"));
        checks.add(new Check("SHIFTS", !scheduled.isEmpty(), "Add a shift long enough for the service and cleanup during salon hours.", "schedule"));
        var global = checks.stream().filter(c -> !c.ready && !c.code.equals("ASSIGNMENTS") && !c.code.equals("SHIFTS"))
            .findFirst().orElse(null);
        var unavailable = new ArrayList<Unavailable>();
        for (var service : catalog) {
            long id = (long) service.get("id");
            String name = (String) service.get("name");
            if (global != null) unavailable.add(new Unavailable(id, name, global.code, global.message));
            else if (!assigned.contains(id)) unavailable.add(new Unavailable(id, name, "ASSIGNMENTS", "No bookable barber is assigned to this service."));
            else if (!scheduled.contains(id)) unavailable.add(new Unavailable(id, name, "SHIFTS", "No shift fits this service during opening hours."));
        }
        var missing = checks.stream().filter(c -> !c.ready).map(Check::message).toList();
        return new Report((boolean) flags.get("active"), missing.isEmpty(), (boolean) flags.get("instant"),
            (boolean) flags.get("owner_profile"), checks,
            new BookingOptions.Options(missing.isEmpty() ? offers : List.of(), missing, unavailable));
    }
}
