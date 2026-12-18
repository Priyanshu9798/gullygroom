package com.gullygroom.operations;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class VisitsTest {
    @Test void depositIsInPaise() {
        assertEquals(1000,Visits.deposit(new java.math.BigDecimal("200")));
        assertEquals(500,Visits.deposit(new java.math.BigDecimal("50")));
        assertEquals(100,Visits.deposit(new java.math.BigDecimal("5")));
    }
    @Test void onlyExactCapturedTestFeeMatches() {
        var payment=new HashMap<String,Object>();
        payment.put("id","pay_1");
        payment.put("order_id","order_1");
        payment.put("status","captured");
        payment.put("amount",500);
        payment.put("amount_refunded",0);
        payment.put("currency","INR");
        assertTrue(Visits.captured(payment,"order_1",500));
        assertFalse(Visits.captured(payment,"order_2",500));
        Map.of("status","authorized","amount",499,"currency","USD","amount_refunded",1,"id","")
            .forEach((k,v)->{
                var other=new HashMap<>(payment);
                other.put(k,v);
                assertFalse(Visits.captured(other,"order_1",500),k);
            });
    }
@Test void adjacentSlotsRespectCleanup(){
 var now=java.time.Instant.EPOCH;
 assertFalse(Allocation.overlaps(now,now.plusSeconds(60),now.plusSeconds(60),now.plusSeconds(120)));
 assertTrue(Allocation.overlaps(now,now.plusSeconds(61),now.plusSeconds(60),now.plusSeconds(120)));
 }
}
