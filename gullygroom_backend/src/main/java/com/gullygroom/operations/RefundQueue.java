package com.gullygroom.operations;

import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Service
class RefundQueue {

    private static final int MAX_ATTEMPTS = 3;
    private static final Logger log = LoggerFactory.getLogger(RefundQueue.class);
    final SalonAccess a;
    final RazorpayGateway gateway;
    final FinancialLedger ledger;
    final TransactionTemplate tx;
    final OperationalMetrics metrics;

    @Value("${BOOKING_TEST_REFUNDS:false}")
    boolean enabled;

    @Value("${BOOKING_LIVE_REFUNDS_ENABLED:false}")
    boolean liveRefundsEnabled;

    RefundQueue(SalonAccess a, RazorpayGateway gateway, FinancialLedger ledger,
                PlatformTransactionManager transactions) {
        this(a, gateway, ledger, transactions, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    RefundQueue(SalonAccess a, RazorpayGateway gateway, FinancialLedger ledger,
                PlatformTransactionManager transactions, OperationalMetrics metrics) {
        this.a = a;
        this.gateway = gateway;
        this.ledger = ledger;
        this.metrics = metrics;
        this.tx = new TransactionTemplate(transactions);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Scheduled(fixedDelay = 60000)
    public void dispatch() {
        if (metrics == null) dispatchWork(); else metrics.job("refund_dispatch", this::dispatchWork);
    }

    private void dispatchWork() {
        if (!dispatchEnabled()) return;
        Claim claim = tx.execute(status -> {
            var rows = a.db.queryForList(
                """
                select payment,amount,attempts from visit_refunds
                where status='QUEUED' and retry_at<=clock_timestamp()
                order by updated,payment limit 1 for update skip locked
                """
            );
            if (rows.isEmpty()) return null;
            var row = rows.getFirst();
            String payment = (String) row.get("payment");
            int attempts = (int) row.get("attempts") + 1;
            // Commit the uncertain state before the external POST. An interrupted worker
            // cannot expose this payment as QUEUED to another worker.
            a.db.update("update visit_refunds set status='REVIEW',attempts=?,last_error='PROVIDER_OUTCOME_UNCERTAIN',updated=clock_timestamp() where payment=?",
                attempts, payment);
            return new Claim(payment, (int) row.get("amount"), attempts);
        });
        if (claim == null) return;
        String payment = claim.payment();
        int amount = claim.amount();
        int attempts = claim.attempts();
        Map<?, ?> refund;
        try {
            // A stable header is sent, but provider idempotency is not assumed.
            refund = gateway.refund(payment, amount);
        } catch (RestClientResponseException rejected) {
            int code = rejected.getStatusCode().value();
            logProviderRejection(rejected, amount, attempts);
            // A timeout or server error can follow a successful provider write.
            // Only an explicit throttling rejection is safe to retry automatically.
            failure(payment, attempts, code == 429, "HTTP_" + code);
            return;
        } catch (ResponseStatusException unavailable) {
            // The gateway may reject dispatch locally when test credentials are not configured.
            int code = unavailable.getStatusCode().value();
            failure(payment, attempts, code == 408 || code == 429 || code >= 500, "GATEWAY_HTTP_" + code);
            return;
        } catch (RestClientException unavailable) {
            // The provider may have accepted the refund before the connection failed.
            failure(payment, attempts, false, "PROVIDER_OUTCOME_UNCERTAIN");
            return;
        }

        if (
            refund == null ||
                !payment.equals(refund.get("payment_id")) ||
                !String.valueOf(amount).equals(String.valueOf(refund.get("amount"))) ||
                !(refund.get("id") instanceof String reference) ||
                !reference.startsWith("rfnd_")
        ) {
            failure(payment, attempts, false, "INVALID_PROVIDER_RESPONSE");
            return;
        }
        String status = switch (String.valueOf(refund.get("status"))) {
            case "processed" -> "PROCESSED";
            case "pending" -> "PENDING";
            case "failed" -> "FAILED";
            default -> "REVIEW";
        };
        tx.executeWithoutResult(ignored -> {
            int updated = a.db.update(
                """
                update visit_refunds set reference=?,status=?,attempts=?,last_error=?,updated=clock_timestamp()
                where payment=? and status='REVIEW' and attempts=?
                """,
                reference,
                status,
                attempts,
                status.equals("REVIEW") ? "UNKNOWN_PROVIDER_STATUS" : null,
                payment,
                attempts
            );
            if (updated != 1) throw new IllegalStateException("Refund claim changed during completion");
            if (status.equals("PROCESSED")) ledger.refundProcessed(reference, payment);
        });
    }

    boolean dispatchEnabled() {
        return ((gateway.mode == null || "test".equals(gateway.mode)) && enabled) ||
            ("live".equals(gateway.mode) && liveRefundsEnabled);
    }

    static void logProviderRejection(RestClientResponseException rejected, int amount, int attempts) {
        var detail = RefundProviderError.from(rejected.getResponseBodyAsByteArray());
        log.warn("refund_provider_rejected status={} error_code={} error_description={} amount_paise={} attempt={}",
            rejected.getStatusCode().value(), detail.code(), detail.description(), amount, attempts);
    }

    private void failure(String payment, int attempts, boolean retryable, String error) {
        boolean willRetry = retryable && attempts < MAX_ATTEMPTS;
        int waitMinutes = willRetry ? 1 << (attempts - 1) : 0;
        tx.executeWithoutResult(ignored -> a.db.update(
            """
            update visit_refunds set status=?,attempts=?,last_error=?,updated=clock_timestamp(),
                retry_at=clock_timestamp()+? * interval '1 minute'
            where payment=? and status='REVIEW' and attempts=?
            """,
            willRetry ? "QUEUED" : "REVIEW",
            attempts,
            error,
            waitMinutes,
            payment,
            attempts
        ));
    }

    private record Claim(String payment, int amount, int attempts) {}
}
