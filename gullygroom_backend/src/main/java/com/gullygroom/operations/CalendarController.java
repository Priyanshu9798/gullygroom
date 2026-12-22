package com.gullygroom.operations;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
class CalendarController {

    private static final String ROOT = "/owner/shops/{shop}";
    private static final String PERSON = ROOT + "/staff/{staff}";
    private static final String SELF = "/staff/shops/{shop}/{staff}";
    private final ScheduleService schedule;
    private final LeaveService leave;

    CalendarController(ScheduleService schedule, LeaveService leave) {
        this.schedule = schedule;
        this.leave = leave;
    }

    @GetMapping(PERSON + "/schedule")
    ScheduleService.Week week(@PathVariable long shop, @PathVariable long staff) {
        return schedule.get(shop, staff, false);
    }

    @GetMapping(SELF + "/schedule")
    ScheduleService.Week mine(@PathVariable long shop, @PathVariable long staff) {
        return schedule.get(shop, staff, true);
    }

    @PutMapping(PERSON + "/schedule")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void update(
        @PathVariable long shop,
        @PathVariable long staff,
        @RequestBody @Valid ScheduleService.Week p
    ) {
        schedule.replace(shop, staff, p);
    }

    @GetMapping(ROOT + "/leaves")
    List<Responses.Leave> all(@PathVariable long shop) {
        return leave.list(shop, null).stream().map(Responses.Leave::from).toList();
    }

    @GetMapping(SELF + "/leaves")
    List<Responses.Leave> history(@PathVariable long shop, @PathVariable long staff) {
        return leave.list(shop, staff).stream().map(Responses.Leave::from).toList();
    }

    @PostMapping(SELF + "/leaves")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void apply(
        @PathVariable long shop,
        @PathVariable long staff,
        @RequestBody @Valid LeaveService.Request p
    ) {
        leave.create(shop, staff, p, false);
    }

    @PostMapping(PERSON + "/leaves")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void recordLeave(
        @PathVariable long shop,
        @PathVariable long staff,
        @RequestBody @Valid LeaveService.Request p
    ) {
        leave.create(shop, staff, p, true);
    }

    @DeleteMapping(SELF + "/leaves/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void cancel(
        @PathVariable long shop,
        @PathVariable long staff,
        @PathVariable long id,
        @RequestParam long version
    ) {
        leave.cancel(shop, staff, id, version);
    }

    @PatchMapping(ROOT + "/leaves/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void review(@PathVariable long shop, @PathVariable long id, @RequestBody @Valid LeaveService.Review p) {
        leave.review(shop, id, p);
    }
}
