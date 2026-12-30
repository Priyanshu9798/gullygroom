package com.gullygroom.operations;

import com.gullygroom.common.exception.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
class ScheduleService {

    record Window(
        @Min(1) @Max(7) int weekday,
        LocalDate workDate,
        @NotNull @Pattern(regexp = "SHIFT|BREAK|OFF") String kind,
        @Size(max = 80) String label,
        @NotNull LocalTime starts,
        @NotNull LocalTime ends
    ) {
        boolean contains(LocalTime from, LocalTime to) {
            return !starts.isAfter(from) && !ends.isBefore(to);
        }

        boolean overlaps(LocalTime from, LocalTime to) {
            return starts.isBefore(to) && ends.isAfter(from);
        }
    }

    record Week(@NotNull Long version, @NotNull @Size(max = 250) List<@NotNull @Valid Window> windows) {}

    private final SalonAccess access;

    ScheduleService(SalonAccess access) {
        this.access = access;
    }

    ZoneId zone(long shop) {
        String timezone = access.db.queryForObject(
            "select coalesce((select timezone from shop_addresses where shop_id=?),'Asia/Kolkata')",
            String.class,
            shop
        );
        try {
            return ZoneId.of(timezone);
        } catch (DateTimeException invalid) {
            throw new BusinessRuleException("Invalid salon timezone.");
        }
    }

    List<Window> hours(long shop, int weekday, LocalDate date) {
        if (date != null) {
            record HourRow(int priority,Window window) {}
            var rows = SlotTrace.query("business_hours_query", () -> access.db.query(
                """
                select priority,kind,starts,ends from (
                  select 0 priority,case when closed then 'OFF' else 'SHIFT' end kind,
                    special_open_time starts,special_close_time ends,closed,start_date
                  from shop_holidays where shop_id=? and ? between start_date and end_date
                  union all
                  select 1 priority,'SHIFT' kind,i.start_time starts,i.end_time ends,false closed,null::date start_date
                  from shop_business_hours h join shop_business_intervals i on h.id=i.business_hour_id
                  where h.shop_id=? and h.day_of_week=? and not h.closed
                ) hours order by priority,closed desc,start_date desc,starts
                """,
                (rs, n) -> new HourRow(rs.getInt("priority"),new Window(weekday,date,rs.getString("kind"),null,
                    rs.getObject("starts",LocalTime.class),rs.getObject("ends",LocalTime.class))),
                shop,date,shop,weekday
            ));
            if (rows.isEmpty()) return List.of();
            if ("OFF".equals(rows.getFirst().window().kind())) return List.of();
            // The first dated holiday overrides recurring business intervals.
            if (rows.getFirst().priority()==0) return List.of(rows.getFirst().window());
            return rows.stream().map(HourRow::window).toList();
        }
        return SlotTrace.query("business_hours_query", () -> access.db.query(
            """
            select i.start_time,i.end_time from shop_business_hours h join shop_business_intervals i
            on h.id=i.business_hour_id where h.shop_id=? and h.day_of_week=? and not h.closed
            """,
            (rs, n) ->
                new Window(
                    weekday,
                    null,
                    "SHIFT",
                    null,
                    rs.getObject(1, LocalTime.class),
                    rs.getObject(2, LocalTime.class)
                ),
            shop,
            weekday
        ));
    }

    List<Window> windows(long shop, long staff) {
        return access.db.query(
            """
            select weekday,work_date,kind,label,starts,ends from staff_windows
            where shop_id=? and staff_id=? order by work_date,weekday,starts
            """,
            (rs, n) -> readWindow(rs),
            shop,
            staff
        );
    }

    private static Window readWindow(java.sql.ResultSet row) throws java.sql.SQLException {
        return new Window(
            row.getInt("weekday"),
            row.getObject("work_date", LocalDate.class),
            row.getString("kind"),
            row.getString("label"),
            row.getObject("starts", LocalTime.class),
            row.getObject("ends", LocalTime.class)
        );
    }

    private record StaffWindow(long staff, Window window) {}

    Map<Long, List<Window>> windowsForDate(long shop, Set<Long> staff, LocalDate date) {
        if (staff.isEmpty()) return Map.of();

        String placeholders = String.join(",", Collections.nCopies(staff.size(), "?"));
        var args = new ArrayList<Object>();
        args.add(shop);
        args.addAll(staff);
        args.add(date);
        args.add(date.getDayOfWeek().getValue());
        var rows = SlotTrace.query("staff_windows", () -> access.db.query(
            """
            select staff_id,weekday,work_date,kind,label,starts,ends from staff_windows
            where shop_id=? and staff_id in (%s)
              and (work_date=? or (work_date is null and weekday=?))
            order by staff_id,starts
            """.formatted(placeholders),
            (row, index) -> new StaffWindow(row.getLong("staff_id"), readWindow(row)),
            args.toArray()
        ));

        Map<Long, List<Window>> weekly = new HashMap<>();
        Map<Long, List<Window>> overrides = new HashMap<>();
        for (var row : rows) {
            var byStaff = row.window().workDate() == null ? weekly : overrides;
            byStaff.computeIfAbsent(row.staff(), ignored -> new ArrayList<>()).add(row.window());
        }
        // Any dated window replaces the full recurring day, including an explicit day off.
        weekly.putAll(overrides);
        return weekly;
    }

    Week get(long shop, long staff, boolean mine) {
        if (mine) access.member(shop, staff);
        else access.owner(shop);
        Long version = (Long) access
            .one("select version from shop_staff where shop_id=? and id=? for share", shop, staff)
            .get("version");
        return new Week(version, windows(shop, staff));
    }

    static void validate(List<Window> windows) {
        for (var w : windows) {
            if (
                !w.starts.isBefore(w.ends) ||
                w.starts.getNano() != 0 ||
                w.ends.getNano() != 0 ||
                (w.workDate != null && w.workDate.getDayOfWeek().getValue() != w.weekday)
            ) throw new BusinessRuleException("Use ordered times on a single matching day.");
            boolean inside = false;
            for (var other : windows) {
                if (
                    w == other || w.weekday != other.weekday || !Objects.equals(w.workDate, other.workDate)
                ) continue;
                if (
                    w.kind.equals("OFF") ||
                    other.kind.equals("OFF") ||
                    (w.kind.equals(other.kind) && w.overlaps(other.starts, other.ends))
                ) throw new BusinessRuleException("Remove conflicting hours or the day off.");
                if (other.kind.equals("SHIFT") && other.contains(w.starts, w.ends)) inside = true;
            }
            if (w.kind.equals("BREAK") && !inside) throw new BusinessRuleException(
                "A break must fit inside one shift."
            );
        }
    }

    void replace(long shop, long staff, Week week) {
        access.lock(shop);
        validate(week.windows);
 if(access.exists("select 1 from gg_visits where shop=? and staff=? and released>clock_timestamp() and state in ('REQUESTED','PAY','CONFIRMED','CHECKED_IN','IN_PROGRESS')",shop,staff))
 throw new BusinessRuleException("Resolve scheduled appointments before replacing this schedule.");
        Map<String, List<Window>> days = new HashMap<>();
        for (var w : week.windows) {
            if (
                w.kind.equals("SHIFT") &&
                days
                    .computeIfAbsent(w.weekday + ":" + w.workDate, k -> hours(shop, w.weekday, w.workDate))
                    .stream()
                    .noneMatch(span -> span.contains(w.starts, w.ends))
            ) throw new BusinessRuleException("Each shift must fit inside salon opening hours.");
        }
        SalonAccess.changed(
            access.db.update(
                """
                update shop_staff set version=version+1,updated_at=now()
                where shop_id=? and id=? and version=? and status<>'ARCHIVED'
                """,
                shop,
                staff,
                week.version
            )
        );
        access.db.update("delete from staff_windows where shop_id=? and staff_id=?", shop, staff);
        access.db.batchUpdate(
            """
            insert into staff_windows(shop_id,staff_id,weekday,work_date,kind,label,starts,ends)
            values(?,?,?,?,?,?,?,?)
            """,
            week.windows
                .stream()
                .map(w -> new Object[] {
                    shop,
                    staff,
                    w.weekday,
                    w.workDate,
                    w.kind,
                    w.label,
                    w.starts,
                    w.ends,
                })
                .toList()
        );
    }
}
