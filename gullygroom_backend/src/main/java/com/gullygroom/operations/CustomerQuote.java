package com.gullygroom.operations;

import com.gullygroom.operations.Allocation.Pick;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** Public booking quote shape. Internal policy and salon/platform revenue stay server-side. */
record CustomerQuote(
    Pick pick,
    BigDecimal price,
    int token,
    Instant completion,
    Instant release,
    String barber,
    int seat,
    List<AssignmentService.Offer> items,
    boolean additional,
    BigDecimal atSalon,
    CustomerPricing pricing,
    long offerCampaignId,
    long offerSavingsPaise,
    long salonOfferId,
    long salonOfferSavingsPaise
) {
    static CustomerQuote from(Allocation.Quote quote) {
        return new CustomerQuote(quote.pick(), quote.price(), quote.token(), quote.completion(),
            quote.release(), quote.barber(), quote.seat(), quote.items(), quote.additional(),
            "SPLIT".equals(quote.pricing().paymentMode()) ? quote.atSalon() : BigDecimal.ZERO,
            CustomerPricing.from(quote.pricing()), quote.offerCampaignId(), quote.offerSavingsPaise(),
            quote.salonOfferId(), quote.salonOfferSavingsPaise());
    }

    record CustomerPricing(
        String paymentMode,
        long serviceAmountPaise,
        long customerFeePaise,
        long customerTotalPaise,
        long platformChargePaise,
        long salonAmountPaise,
        boolean customerFeeWaived
    ) {
        static CustomerPricing from(PricingEngine.Breakdown breakdown) {
            return new CustomerPricing(breakdown.paymentMode(), breakdown.serviceAmountPaise(),
                breakdown.customerFeePaise(), breakdown.customerTotalPaise(),
                breakdown.platformChargePaise(),
                "SPLIT".equals(breakdown.paymentMode()) ? breakdown.salonAmountPaise() : 0,
                breakdown.customerFeeWaived());
        }
    }
}
