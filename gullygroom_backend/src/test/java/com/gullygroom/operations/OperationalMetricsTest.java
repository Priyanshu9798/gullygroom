package com.gullygroom.operations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

class OperationalMetricsTest {
    @Test
    void fixedBacklogLabelsAndSuccessfulJob() {
        try (var registry = new SimpleMeterRegistry()) {
            var metrics = new OperationalMetrics(registry);
            metrics.snapshot("refund_review", 4, 120);
            metrics.job("financial_incidents", () -> {});
            assertThat(registry.get("gullygroom.backlog.count").tag("kind", "refund_review").gauge().value()).isEqualTo(4);
            assertThat(registry.get("gullygroom.backlog.oldest.seconds").tag("kind", "refund_review").gauge().value()).isEqualTo(120);
            assertThat(registry.get("gullygroom.job.executions").tag("job", "financial_incidents").tag("outcome", "success").counter().count()).isEqualTo(1);
            assertThat(registry.get("gullygroom.job.duration").tag("job", "financial_incidents").tag("outcome", "success").timer().count()).isEqualTo(1);
            assertThat(registry.get("gullygroom.job.last.success.epoch.seconds").tag("job", "financial_incidents").gauge().value()).isPositive();
            assertThatThrownBy(() -> metrics.snapshot("salon_123", 1, 1)).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void failedJobHasNoNewSuccessTimestamp() {
        try (var registry = new SimpleMeterRegistry()) {
            var metrics = new OperationalMetrics(registry);
            assertThatThrownBy(() -> metrics.job("settlement_digest", () -> { throw new IllegalStateException("secret"); }))
                .isInstanceOf(IllegalStateException.class);
            assertThat(registry.get("gullygroom.job.executions").tag("job", "settlement_digest").tag("outcome", "failure").counter().count()).isEqualTo(1);
            assertThat(registry.get("gullygroom.job.last.success.epoch.seconds").tag("job", "settlement_digest").gauge().value()).isZero();
            assertThat(registry.getMeters().toString()).doesNotContain("secret");
        }
    }

    @Test
    void fixedRequestDeliveryAndCriticalJobLabels() {
        try (var registry = new SimpleMeterRegistry()) {
            var metrics = new OperationalMetrics(registry);
            metrics.request("booking_hold", 409);
            metrics.request("payment_verify", 200);
            metrics.paymentVerification(false);
            metrics.delivery("booking_email", "retry", 2);
            metrics.delivery("settlement_digest", "review", 1);
            metrics.job("visit_expiry", () -> {});
            metrics.job("refund_dispatch", () -> {});
            assertThat(registry.get("gullygroom.financial.request.outcomes")
                .tags("kind", "booking_hold", "outcome", "client_error").counter().count()).isEqualTo(1);
            assertThat(registry.get("gullygroom.payment.verification.results")
                .tag("outcome", "not_confirmed").counter().count()).isEqualTo(1);
            assertThat(registry.get("gullygroom.email.delivery.outcomes")
                .tags("kind", "booking_email", "outcome", "retry").counter().count()).isEqualTo(2);
            assertThat(registry.get("gullygroom.job.executions")
                .tags("job", "refund_dispatch", "outcome", "success").counter().count()).isEqualTo(1);
            assertThatThrownBy(() -> metrics.delivery("customer_123", "retry", 1))
                .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> metrics.request("visit_123", 200))
                .isInstanceOf(IllegalArgumentException.class);
        }
    }
}
