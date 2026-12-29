package com.gullygroom.operations;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Component;

/** Fixed-cardinality operational signals. No identifiers or exception text become labels. */
@Component
public class OperationalMetrics {
    private static final Set<String> JOBS = Set.of("financial_incidents", "visit_notifications", "settlement_digest",
        "visit_expiry", "refund_dispatch");
    private static final Set<String> OUTCOMES = Set.of("success", "failure");
    private static final Set<String> DELIVERY_KINDS = Set.of("booking_email", "settlement_digest");
    private static final Set<String> DELIVERY_OUTCOMES = Set.of("accepted", "retry", "failed", "review", "skipped");
    private static final Set<String> REQUEST_KINDS = Set.of("booking_hold", "payment_verify");
    private static final Set<String> REQUEST_OUTCOMES = Set.of("success", "client_error", "server_error");
    private static final Set<String> BACKLOGS = Set.of("refund_review", "reconciliation_open",
        "financial_email_review", "settlement_failure");
    private final MeterRegistry registry;
    private final Map<String, AtomicLong> backlog = new ConcurrentHashMap<>();
    private final Map<String, AtomicLong> oldest = new ConcurrentHashMap<>();
    private final Map<String, AtomicLong> lastSuccess = new ConcurrentHashMap<>();

    public OperationalMetrics(MeterRegistry registry) {
        this.registry = registry;
        for (String kind : BACKLOGS) {
            backlog.put(kind, new AtomicLong());
            Gauge.builder("gullygroom.backlog.count", backlog.get(kind), AtomicLong::get)
                .tag("kind", kind).register(registry);
            if (!"settlement_failure".equals(kind)) {
                oldest.put(kind, new AtomicLong());
                Gauge.builder("gullygroom.backlog.oldest.seconds", oldest.get(kind), AtomicLong::get)
                    .tag("kind", kind).register(registry);
            }
        }
        for (String job : JOBS) {
            lastSuccess.put(job, new AtomicLong());
            Gauge.builder("gullygroom.job.last.success.epoch.seconds", lastSuccess.get(job), AtomicLong::get)
                .tag("job", job).register(registry);
        }
    }

    void snapshot(String kind, long count, long ageSeconds) {
        if (!BACKLOGS.contains(kind)) throw new IllegalArgumentException("Unknown backlog kind");
        backlog.get(kind).set(Math.max(0, count));
        if (oldest.containsKey(kind)) oldest.get(kind).set(Math.max(0, ageSeconds));
    }

    void job(String name, Runnable action) {
        if (!JOBS.contains(name)) throw new IllegalArgumentException("Unknown job");
        long start = System.nanoTime();
        String outcome = "failure";
        try {
            action.run();
            outcome = "success";
            lastSuccess.get(name).set(java.time.Instant.now().getEpochSecond());
        } finally {
            recordJob(name, outcome, System.nanoTime() - start);
        }
    }

    void delivery(String kind, String outcome, long count) {
        if (!DELIVERY_KINDS.contains(kind) || !DELIVERY_OUTCOMES.contains(outcome))
            throw new IllegalArgumentException("Unknown delivery metric label");
        if (count > 0) Counter.builder("gullygroom.email.delivery.outcomes")
            .tags("kind", kind, "outcome", outcome).register(registry).increment(count);
    }

    void request(String kind, int status) {
        if (!REQUEST_KINDS.contains(kind)) throw new IllegalArgumentException("Unknown request metric label");
        String outcome = status < 400 ? "success" : status < 500 ? "client_error" : "server_error";
        if (!REQUEST_OUTCOMES.contains(outcome)) throw new IllegalArgumentException("Unknown request outcome");
        Counter.builder("gullygroom.financial.request.outcomes")
            .tags("kind", kind, "outcome", outcome).register(registry).increment();
    }

    void paymentVerification(boolean confirmed) {
        Counter.builder("gullygroom.payment.verification.results")
            .tag("outcome", confirmed ? "confirmed" : "not_confirmed")
            .register(registry).increment();
    }

    private void recordJob(String job, String outcome, long nanos) {
        if (!JOBS.contains(job) || !OUTCOMES.contains(outcome)) throw new IllegalArgumentException("Unknown metric label");
        Counter.builder("gullygroom.job.executions").tags("job", job, "outcome", outcome)
            .register(registry).increment();
        Timer.builder("gullygroom.job.duration").tags("job", job, "outcome", outcome)
            .register(registry).record(Math.max(0, nanos), java.util.concurrent.TimeUnit.NANOSECONDS);
    }
}
