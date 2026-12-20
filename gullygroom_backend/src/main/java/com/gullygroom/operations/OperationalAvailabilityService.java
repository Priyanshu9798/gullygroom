package com.gullygroom.operations;

import com.gullygroom.common.exception.*;
import jakarta.validation.constraints.*;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Operational checks only. This neither checks appointments nor reserves resources. */
@Service
@Transactional(
    readOnly = true,
    isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ
)
public class OperationalAvailabilityService {

    public record Proposal(
        @Positive long staffId,
        @Positive long chairId,
        @Positive long serviceId,
        @NotNull Instant start
    ) {}

    public record Result(
        boolean eligible,
        List<String> reasons,
        ServiceTerms terms,
        Instant completion,
        Instant release
    ) {}

    private final SalonAccess access;
    private final ScheduleService schedule;
    private final AssignmentService assignments;
    private final Clock clock;

    OperationalAvailabilityService(
        SalonAccess access,
        ScheduleService schedule,
        AssignmentService assignments,
        Clock clock
    ) {
        this.access = access;
        this.schedule = schedule;
        this.assignments = assignments;
        this.clock = clock;
    }

    Result ownerCheck(long shop, Proposal p) {
        access.owner(shop);
        return evaluate(shop, p);
    }

    public Result evaluate(long shop, Proposal p) {
        var reasons = new ArrayList<String>();
        if (!access.exists("select 1 from shops where id=? and status='ACTIVE'", shop)) reasons.add(
            "SHOP_INACTIVE"
        );
        if (
            !access.exists(
                "select 1 from shop_staff where shop_id=? and id=? and status='ACTIVE' and bookable",
                shop,
                p.staffId
            )
        ) reasons.add("STAFF_INACTIVE");
        if (
            !access.exists(
                "select 1 from shop_services where shop_id=? and id=? and status='ACTIVE'",
                shop,
                p.serviceId
            )
        ) reasons.add("SERVICE_INACTIVE");
        var chair = access.db.queryForList(
            "select status from shop_chairs where shop_id=? and id=?",
            String.class,
            shop,
            p.chairId
        );
        if (chair.contains("MAINTENANCE")) reasons.add("CHAIR_UNDER_MAINTENANCE");
        else if (!chair.contains("ACTIVE")) reasons.add("CHAIR_INACTIVE");
        if (p.start == null || p.start.isBefore(clock.instant())) reasons.add("INVALID_TIME_RANGE");
        if (!reasons.isEmpty()) return new Result(false, reasons, null, null, null);
        var offers = assignments.offers(shop, p.staffId, p.serviceId);
        if (offers.isEmpty()) {
            boolean linked = access.exists(
                "select 1 from staff_services where shop_id=? and staff_id=? and service_id=? and active",
                shop,
                p.staffId,
                p.serviceId
            );
            return new Result(
                false,
                List.of(linked ? "OUTSIDE_WORKING_HOURS" : "STAFF_NOT_ASSIGNED"),
                null,
                null,
                null
            );
        }
        var terms = offers.getFirst().terms();
        int minimum = access.db.queryForObject("select cleanup_floor from shops where id=?", Integer.class, shop);
        terms = new ServiceTerms(terms.price(), terms.duration(), Math.max(terms.buffer(), minimum));
        Instant release = terms.release(p.start);
        var zone = schedule.zone(shop);
        var start = p.start.atZone(zone);
        var end = release.atZone(zone);
        var date = start.toLocalDate();
        int day = date.getDayOfWeek().getValue();
        var from = start.toLocalTime();
        var to = end.toLocalTime();
        if (
            !end.toLocalDate().equals(date) ||
            !from.isBefore(to) ||
            !start.getOffset().equals(end.getOffset())
        ) reasons.add("INVALID_TIME_RANGE");
        if (
            schedule
                .hours(shop, day, date)
                .stream()
                .noneMatch(h -> h.contains(from, to))
        ) reasons.add("SHOP_CLOSED");
        var week = schedule.windows(shop, p.staffId);
        boolean special = week.stream().anyMatch(w -> date.equals(w.workDate()));
        var today = week
            .stream()
            .filter(w -> w.weekday() == day && (special ? date.equals(w.workDate()) : w.workDate() == null))
            .toList();
        if (today.stream().noneMatch(w -> w.kind().equals("SHIFT") && w.contains(from, to))) reasons.add(
            "OUTSIDE_WORKING_HOURS"
        );
        if (today.stream().anyMatch(w -> w.kind().equals("BREAK") && w.overlaps(from, to))) reasons.add(
            "STAFF_ON_BREAK"
        );
        if (
            access.exists(
                """
                select 1 from staff_leaves where shop_id=? and staff_id=? and status='APPROVED' and starts<? and ends>?
                """,
                shop,
                p.staffId,
                Timestamp.from(release),
                Timestamp.from(p.start)
            )
        ) reasons.add("STAFF_ON_LEAVE");
        if (
            access.exists(
                """
                select 1 from chair_unavailability where shop_id=? and chair_id=? and cancelled_at is null and starts<? and ends>?
                """,
                shop,
                p.chairId,
                Timestamp.from(release),
                Timestamp.from(p.start)
            )
        ) reasons.add("CHAIR_UNDER_MAINTENANCE");
        return new Result(reasons.isEmpty(), reasons, terms, terms.completion(p.start), release);
    }
}
