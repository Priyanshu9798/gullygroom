package com.gullygroom.operations;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class PricingEngineTest {

    private PricingEngine.Policy policy(
        PricingEngine.Model model,
        PricingEngine.PaymentMode mode,
        long minimum
    ) {
        return new PricingEngine.Policy(1, null, 1, model, mode, 300, 300, 400, 600, 5000, minimum);
    }

    @Test
    void defaultModelConservesTheTwoHundredRupeeSplit() {
        var result = PricingEngine.calculate(
            policy(PricingEngine.Model.CUSTOMER_PLUS_COMMISSION, PricingEngine.PaymentMode.SPLIT, 0),
            new BigDecimal("200.00"),
            false
        );

        assertEquals(20_000, result.serviceAmountPaise());
        assertEquals(300, result.customerFeePaise());
        assertEquals(800, result.commissionPaise());
        assertEquals(1_100, result.platformRevenuePaise());
        assertEquals(1_100, result.platformChargePaise());
        assertEquals(20_300, result.customerTotalPaise());
        assertEquals(19_200, result.salonAmountPaise());
        assertEquals(result.customerTotalPaise(), result.platformChargePaise() + result.salonAmountPaise());
    }

    @Test
    void fullOnlineChargesTheWholeCustomerTotalAndKeepsSalonEntitlementSeparate() {
        var result = PricingEngine.calculate(
            policy(PricingEngine.Model.CUSTOMER_PLUS_COMMISSION, PricingEngine.PaymentMode.FULL_ONLINE, 0),
            new BigDecimal("200.00"),
            false
        );

        assertEquals(20_300, result.platformChargePaise());
        assertEquals(19_200, result.salonAmountPaise());
    }

    @Test
    void combinedMinimumSplitsThePlatformFeeByTheConfiguredAllocation() {
        var result = PricingEngine.calculate(
            policy(PricingEngine.Model.COMBINED_MINIMUM, PricingEngine.PaymentMode.SPLIT, 0),
            new BigDecimal("200.00"),
            false
        );

        assertEquals(400, result.customerFeePaise());
        assertEquals(400, result.commissionPaise());
        assertEquals(800, result.platformRevenuePaise());
        assertEquals(19_600, result.salonAmountPaise());
    }

    @Test
    void commissionIsCappedByTheServiceAmountForLowPricedServices() {
        var result = PricingEngine.calculate(
            policy(PricingEngine.Model.CUSTOMER_PLUS_COMMISSION, PricingEngine.PaymentMode.SPLIT, 0),
            new BigDecimal("1.00"),
            false
        );

        assertEquals(100, result.commissionPaise());
        assertEquals(0, result.salonAmountPaise());
        assertEquals(400, result.customerTotalPaise());
    }

    @Test
    void directWalkInsCarryNoPlatformFeeOrCommission() {
        var result = PricingEngine.calculate(
            policy(PricingEngine.Model.CUSTOMER_PLUS_COMMISSION, PricingEngine.PaymentMode.SPLIT, 0),
            new BigDecimal("200.00"),
            true
        );

        assertEquals("WALK_IN", result.paymentMode());
        assertEquals(0, result.platformChargePaise());
        assertEquals(0, result.platformRevenuePaise());
        assertEquals(20_000, result.salonAmountPaise());
    }

    @Test
    void minimumBookingValueIsEnforcedAndRupeesMustConvertExactlyToPaise() {
        var policy = policy(PricingEngine.Model.CUSTOMER_PLUS_COMMISSION, PricingEngine.PaymentMode.SPLIT, 10_000);
        assertThrows(IllegalArgumentException.class, () ->
            PricingEngine.calculate(policy, new BigDecimal("99.99"), false)
        );
        assertThrows(ArithmeticException.class, () ->
            PricingEngine.calculate(policy, new BigDecimal("100.001"), false)
        );
    }
}
