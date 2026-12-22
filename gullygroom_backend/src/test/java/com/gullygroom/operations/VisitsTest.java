package com.gullygroom.operations;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.Test;

class VisitsTest {

    @Test
    void retryDigestBindsPayload() {
        assertNotEquals(Visits.hash("a"), Visits.hash("b"));
        assertEquals(Visits.hash("a"), Visits.hash("a"));
    }

    @Test
    void onlyExactCapturedTestFeeMatches() {
        var payment = new HashMap<String, Object>();
        payment.put("id", "pay_1");
        payment.put("order_id", "order_1");
        payment.put("status", "captured");
        payment.put("amount", 500);
        payment.put("amount_refunded", 0);
        payment.put("currency", "INR");
        assertTrue(Visits.captured(payment, "order_1", 500));
        assertFalse(Visits.captured(payment, "order_2", 500));
        Map.of(
            "status",
            "authorized",
            "amount",
            499,
            "currency",
            "USD",
            "amount_refunded",
            1,
            "id",
            ""
        ).forEach((k, v) -> {
            var other = new HashMap<>(payment);
            other.put(k, v);
            assertFalse(Visits.captured(other, "order_1", 500), k);
        });
    }

    @Test
    void adjacentSlotsRespectCleanup() {
        var now = java.time.Instant.EPOCH;
        assertFalse(Allocation.overlaps(now, now.plusSeconds(60), now.plusSeconds(60), now.plusSeconds(120)));
        assertTrue(Allocation.overlaps(now, now.plusSeconds(61), now.plusSeconds(60), now.plusSeconds(120)));
    }

    @Test
    void signature() {
        var data = "The quick brown fox jumps over the lazy dog".getBytes(
            java.nio.charset.StandardCharsets.UTF_8
        );
        var signature = "f7bc83f430538424b13298e6aa6fb143ef4d59a14946175997479dbc2d1a3cd8";
        assertTrue(RazorpayGateway.valid("key", data, signature));
        assertFalse(RazorpayGateway.valid("wrong", data, signature));
        assertFalse(RazorpayGateway.valid("", data, ""));
    }
}
