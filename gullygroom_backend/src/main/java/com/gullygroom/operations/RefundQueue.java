package com.gullygroom.operations;

import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class RefundQueue {

    final SalonAccess a;
    final RazorpayGateway gateway;

    @Value("${BOOKING_TEST_REFUNDS:false}")
    boolean enabled;

    RefundQueue(SalonAccess a, RazorpayGateway gateway) {
        this.a = a;
        this.gateway = gateway;
    }

    @Scheduled(fixedDelay = 60000)
    @Transactional
    public void dispatch() {
        if (!enabled) return;
        for (var row : a.db.queryForList(
            "select * from visit_refunds where status='QUEUED' order by updated limit 1 for update skip locked"
        )) {
            String payment = (String) row.get("payment");
            int amount = (int) row.get("amount");
            var refund = gateway.refund(payment, amount);
            Allocation.check(
                payment.equals(refund.get("payment_id")) &&
                    String.valueOf(amount).equals(String.valueOf(refund.get("amount"))) &&
                    refund.get("id") instanceof String ref &&
                    ref.startsWith("rfnd_")
            );
            String status = switch (String.valueOf(refund.get("status"))) {
                case "processed" -> "PROCESSED";
                case "pending" -> "PENDING";
                case "failed" -> "FAILED";
                default -> "REVIEW";
            };
            a.db.update(
                "update visit_refunds set reference=?,status=?,updated=now() where payment=?",
                refund.get("id"),
                status,
                payment
            );
        }
    }
}
