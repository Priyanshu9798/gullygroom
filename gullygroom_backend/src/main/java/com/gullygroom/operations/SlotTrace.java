package com.gullygroom.operations;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Request-scoped, sanitized slot timings. Never logs SQL, parameters, identities or quote data. */
public final class SlotTrace {
    private static final Logger log = LoggerFactory.getLogger(SlotTrace.class);
    private static final ThreadLocal<SlotTrace> active = new ThreadLocal<>();
    private final long start = System.nanoTime();
    private final Map<String, Long> nanos = new LinkedHashMap<>();
    private int queries;
    private long controllerAt;

    private SlotTrace() {}

    static void begin() { active.set(new SlotTrace()); }

    static boolean active() { return active.get()!=null; }

    static void controllerEntered() {
        SlotTrace trace = active.get();
        if (trace == null) return;
        trace.controllerAt = System.nanoTime();
        trace.nanos.put("pre_controller", trace.controllerAt - trace.start);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCompletion(int status) {
                    trace.nanos.put("transaction_observed", System.nanoTime() - trace.controllerAt);
                }
            });
        }
    }

    public static <T> T time(String phase, Supplier<T> work) {
        SlotTrace trace = active.get();
        if (trace == null) return work.get();
        long at = System.nanoTime();
        try { return work.get(); }
        finally { trace.nanos.merge(phase, System.nanoTime() - at, Long::sum); }
    }

    static <T> T query(String phase, Supplier<T> work) {
        SlotTrace trace = active.get();
        if (trace != null) trace.queries++;
        return time(phase, work);
    }

    static void finish(int status) {
        SlotTrace trace = active.get();
        active.remove();
        if (trace == null) return;
        StringBuilder phases = new StringBuilder();
        trace.nanos.forEach((name, duration) -> phases.append(' ').append(name)
            .append("_ms=").append(duration / 1_000_000));
        log.info("slot_timing correlation_id={} status={} request_ms={} observed_query_count={}{}",
            MDC.get("correlationId"), status, (System.nanoTime() - trace.start) / 1_000_000,
            trace.queries, phases);
    }
}
