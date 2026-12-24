package com.gullygroom.operations;

import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

@Service
class RefundQueue {

    private static final int MAX_ATTEMPTS = 3;
    final SalonAccess a;
    final RazorpayGateway gateway;
    final FinancialLedger ledger;

    @Value("${BOOKING_TEST_REFUNDS:false}")
    boolean enabled;

    RefundQueue(SalonAccess a, RazorpayGateway gateway, FinancialLedger ledger) {
        this.a = a;
        this.gateway = gateway;
        this.ledger = ledger;
    }

    @Scheduled(fixedDelay = 60000)
    @Transactional
    public void dispatch() {
        if (!enabled) return;
        for (var row : a.db.queryForList(
            """
            select payment,amount,attempts from visit_refunds
            where status='QUEUED' and retry_at<=clock_timestamp()
            order by updated,payment limit 1 for update skip locked
            """
        )) {
            String payment = (String) row.get("payment");
            int amount = (int) row.get("amount");
            int attempts = (int) row.get("attempts") + 1;
            Map<?, ?> refund;
            try {
                // RazorpayGateway keeps the same idempotency key for the same payment.
                refund = gateway.refund(payment, amount);
            } catch (RestClientResponseException rejected) {
                int code = rejected.getStatusCode().value();
                boolean retryable = code == 408 || code == 429 || code >= 500;
                failure(payment, attempts, retryable, "HTTP_" + code);
                continue;
            } catch (ResponseStatusException unavailable) {
                // The gateway may reject dispatch locally when test credentials are not configured.
                int code = unavailable.getStatusCode().value();
                failure(payment, attempts, code == 408 || code == 429 || code >= 500, "GATEWAY_HTTP_" + code);
                continue;
            } catch (RestClientException unavailable) {
                failure(payment, attempts, true, "PROVIDER_UNAVAILABLE");
                continue;
            }

            if (
                refund == null ||
                    !payment.equals(refund.get("payment_id")) ||
                    !String.valueOf(amount).equals(String.valueOf(refund.get("amount"))) ||
                    !(refund.get("id") instanceof String reference) ||
                    !reference.startsWith("rfnd_")
            ) {
                failure(payment, attempts, false, "INVALID_PROVIDER_RESPONSE");
                continue;
            }
            String status = switch (String.valueOf(refund.get("status"))) {
                case "processed" -> "PROCESSED";
                case "pending" -> "PENDING";
                case "failed" -> "FAILED";
                default -> "REVIEW";
            };
            a.db.update(
                """
                update visit_refunds set reference=?,status=?,attempts=?,last_error=?,updated=clock_timestamp()
                where payment=?
                """,
                reference,
                status,
                attempts,
                status.equals("REVIEW") ? "UNKNOWN_PROVIDER_STATUS" : null,
                payment
            );
            if (status.equals("PROCESSED")) ledger.refundProcessed(reference, payment);
        }
    }

    private void failure(String payment, int attempts, boolean retryable, String error) {
        boolean willRetry = retryable && attempts < MAX_ATTEMPTS;
        int waitMinutes = willRetry ? 1 << (attempts - 1) : 0;
        a.db.update(
            """
            update visit_refunds set status=?,attempts=?,last_error=?,updated=clock_timestamp(),
                retry_at=clock_timestamp()+? * interval '1 minute'
            where payment=?
            """,
            willRetry ? "QUEUED" : "REVIEW",
            attempts,
            error,
            waitMinutes,
            payment
        );
    }
}
