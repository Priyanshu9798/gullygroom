package com.gullygroom.operations;

import java.util.*;
import org.springframework.web.bind.annotation.*;

@org.springframework.transaction.annotation.Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
@RestController
@RequestMapping("/api/v1/visits")
class BookingOptions {

    private final SalonAccess access;

    private final BookingReadiness setup;

    BookingOptions(SalonAccess access, BookingReadiness setup) {
        this.setup = setup;
        this.access = access;
    }

    record Options(List<Map<String, Object>> offers, List<String> missing, List<BookingReadiness.Unavailable> unavailable) {}

    @GetMapping("/options")
    public Options options(@RequestParam String slug) {
        access.customer();
        var ids = access.db.queryForList(
            "select id from shops where slug=? and status='ACTIVE'",
            Long.class,
            slug
        );
        return ids.isEmpty()
            ? new Options(List.of(), List.of("Salon temporarily unavailable."), List.of())
            : setup.inspect(ids.getFirst()).options();
    }

    @GetMapping("/readiness/{shop}")
    public List<String> readiness(@PathVariable long shop) {
        access.owner(shop);
        return setup.inspect(shop).options().missing;
    }

    @GetMapping("/readiness/{shop}/details")
    public BookingReadiness.Report details(@PathVariable long shop) {
        access.owner(shop);
        return setup.inspect(shop);
    }
}
