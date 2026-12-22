package com.gullygroom;

import java.time.Instant;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import org.springframework.core.metrics.*;

/** Optional startup timing. Tracks only the synchronous Spring startup thread. */
final class StartupTrace implements ApplicationStartup, AutoCloseable {
    private final Thread owner = Thread.currentThread();
    private final AtomicLong sequence = new AtomicLong();
    private volatile Step current;
    private volatile boolean done;

    private final Thread sampler;

    StartupTrace() {
        sampler = Thread.ofPlatform().daemon().name("startup-trace").start(this::sample);
    }

    @Override
    public void close() {
        done = true;
        sampler.interrupt();
        current = null;
    }

    private void sample() {
        for (int i = 0; i < 36 && !done; i++) {
            Step step = current;
            StringBuilder line = new StringBuilder(Instant.now() + " trace count=" + sequence.get());
            for (int depth = 0; depth < 6 && step != null; depth++, step = step.parent) {
                line.append(" step=").append(step.name).append(" bean=").append(step.bean)
                    .append(" ms=").append((System.nanoTime() - step.start) / 1_000_000);
            }
            System.err.println(line);
            try { Thread.sleep(5000); }
            catch (InterruptedException stop) { return; }
        }
    }

    public StartupStep start(String name) {
        if (done || Thread.currentThread() != owner) return DEFAULT.start(name);
        current = new Step(name, current);
        return current;
    }

    private final class Step implements StartupStep {
        final Step parent;
        final long start = System.nanoTime();
        final long id = sequence.incrementAndGet();
        final String name;
        volatile String bean = "-";

        Step(String name, Step parent) {
            this.name = name.matches("spring[.][a-zA-Z0-9_.-]{1,90}") ? name : "other";
            this.parent = parent;
        }
        public String getName() { return name; }
        public long getId() { return id; }
        public Long getParentId() { return parent == null ? null : parent.id; }
        public Tags getTags() { return Collections::emptyIterator; }
        public StartupStep tag(String key, String value) {
            if ("beanName".equals(key) && value != null && value.matches("[a-zA-Z0-9_.$#&-]{1,140}")) bean = value;
            return this;
        }
        public StartupStep tag(String key, Supplier<String> value) { return this; }
        public void end() { if (current == this) current = parent; }
    }
}
