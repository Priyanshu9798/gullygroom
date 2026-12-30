package com.gullygroom.operations;

import java.util.*;
import org.springframework.web.bind.annotation.*;

@org.springframework.transaction.annotation.Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
@RestController
@RequestMapping("/api/v1/visits")
class BookingOptions {

    private final SalonAccess access;

    private final BookingReadiness setup;
    private final CancellationPolicyService cancellationPolicies;

    BookingOptions(SalonAccess access, BookingReadiness setup, CancellationPolicyService cancellationPolicies) {
        this.setup = setup;
        this.access = access;
        this.cancellationPolicies = cancellationPolicies;
    }

    record Options(List<Map<String, Object>> offers, List<String> missing, List<BookingReadiness.Unavailable> unavailable) {}
    record CustomerCancellationPolicy(long revision, int freeBeforeMinutes, long lateDeductionPaise) {}

    @GetMapping("/cancellation-policy")
    public CustomerCancellationPolicy cancellationPolicy(@RequestParam String slug) {
        access.customer();
        var ids = access.db.queryForList("select id from shops where slug=? and status='ACTIVE'", Long.class, slug);
        if (ids.isEmpty()) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND);
        var policy = cancellationPolicies.effectiveSnapshot(ids.getFirst());
        return new CustomerCancellationPolicy(policy.revision(), policy.freeBeforeMinutes(), policy.lateDeductionPaise());
    }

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
