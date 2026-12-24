package com.gullygroom.operations;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Integer-paise booking pricing. The result is copied onto the booking at hold creation. */
final class PricingEngine {

    enum Model {
        CUSTOMER_PLUS_COMMISSION,
        COMBINED_MINIMUM,
    }

    enum PaymentMode {
        SPLIT,
        FULL_ONLINE,
    }

    record Policy(
        long id,
        Long shopId,
        long revision,
        Model model,
        PaymentMode paymentMode,
        long customerFeePaise,
        long commissionMinimumPaise,
        int commissionRateBps,
        long combinedMinimumPaise,
        int customerAllocationBps,
        long minimumServicePaise
    ) {}

    record Breakdown(
        long policyId,
        Long shopId,
        long policyRevision,
        Model model,
        String paymentMode,
        long serviceAmountPaise,
        long customerFeePaise,
        long commissionPaise,
        long platformRevenuePaise,
        long platformChargePaise,
        long customerTotalPaise,
        long salonAmountPaise,
        int customerAllocationBps,
        int commissionRateBps,
        long commissionMinimumPaise,
        long combinedMinimumPaise,
        long minimumServicePaise,
        boolean customerFeeWaived,
        boolean salonCommissionWaived
    ) {
        int onlineAmount() {
            return Math.toIntExact(platformChargePaise);
        }

        BigDecimal serviceAmount() {
            return BigDecimal.valueOf(serviceAmountPaise, 2);
        }

        BigDecimal salonAmount() {
            return BigDecimal.valueOf(salonAmountPaise, 2);
        }

        Breakdown waiveCustomerFee() {
            if (customerFeePaise == 0) return this;
            long revenue = commissionPaise;
            long charge = "SPLIT".equals(paymentMode) ? revenue : serviceAmountPaise;
            return new Breakdown(policyId,shopId,policyRevision,model,paymentMode,serviceAmountPaise,0,
                commissionPaise,revenue,charge,serviceAmountPaise,salonAmountPaise,
                customerAllocationBps,commissionRateBps,commissionMinimumPaise,combinedMinimumPaise,
                minimumServicePaise,true,salonCommissionWaived);
        }

        Breakdown waiveSalonCommission() {
            if (commissionPaise == 0) return this;
            long revenue = customerFeePaise;
            long charge = "SPLIT".equals(paymentMode) ? revenue : serviceAmountPaise+customerFeePaise;
            return new Breakdown(policyId,shopId,policyRevision,model,paymentMode,serviceAmountPaise,
                customerFeePaise,0,revenue,charge,serviceAmountPaise+customerFeePaise,serviceAmountPaise,
                customerAllocationBps,commissionRateBps,commissionMinimumPaise,combinedMinimumPaise,
                minimumServicePaise,customerFeeWaived,true);
        }

        Breakdown salonFundedDiscount(long discountPaise) {
            if (discountPaise <= 0 || discountPaise > salonAmountPaise) {
                throw new IllegalArgumentException("Salon discount exceeds the salon-funded amount.");
            }
            long netService = serviceAmountPaise - discountPaise;
            long netSalon = salonAmountPaise - discountPaise;
            long netTotal = customerTotalPaise - discountPaise;
            long netCharge = "FULL_ONLINE".equals(paymentMode) ? platformChargePaise - discountPaise : platformChargePaise;
            return new Breakdown(policyId,shopId,policyRevision,model,paymentMode,netService,customerFeePaise,
                commissionPaise,platformRevenuePaise,netCharge,netTotal,netSalon,
                customerAllocationBps,commissionRateBps,commissionMinimumPaise,combinedMinimumPaise,
                minimumServicePaise,customerFeeWaived,salonCommissionWaived);
        }
    }

    private PricingEngine() {}

    static Breakdown calculate(Policy policy, BigDecimal serviceAmount, boolean walkIn) {
        long service = serviceAmount.movePointRight(2).setScale(0, RoundingMode.UNNECESSARY).longValueExact();
        if (service < 0 || (!walkIn && service < policy.minimumServicePaise())) {
            throw new IllegalArgumentException("Service amount is below the configured minimum.");
        }

        long fee = 0;
        long commission = 0;
        long revenue = 0;
        if (!walkIn) {
            long percentage = percentage(service, policy.commissionRateBps());
            if (policy.model() == Model.CUSTOMER_PLUS_COMMISSION) {
                fee = policy.customerFeePaise();
                commission = Math.min(service, Math.max(policy.commissionMinimumPaise(), percentage));
            } else {
                long combined = Math.max(policy.combinedMinimumPaise(), percentage);
                fee = percentageOf(combined, policy.customerAllocationBps());
                commission = combined - fee;
                if (commission > service) {
                    commission = service;
                    fee = combined - commission;
                }
            }
            revenue = Math.addExact(fee, commission);
        }

        long total = Math.addExact(service, fee);
        long salon = service - commission;
        String paymentMode = walkIn ? "WALK_IN" : policy.paymentMode().name();
        long platformCharge = walkIn
            ? 0
            : policy.paymentMode() == PaymentMode.SPLIT ? revenue : total;
        if (platformCharge > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Online payment exceeds the supported provider amount.");
        }
        return new Breakdown(
            policy.id(),
            policy.shopId(),
            policy.revision(),
            policy.model(),
            paymentMode,
            service,
            fee,
            commission,
            revenue,
            platformCharge,
            total,
            salon,
            policy.customerAllocationBps(),
            policy.commissionRateBps(),
            policy.commissionMinimumPaise(),
            policy.combinedMinimumPaise(),
            policy.minimumServicePaise(),
            false,
            false
        );
    }

    private static long percentage(long amount, int basisPoints) {
        return BigDecimal.valueOf(amount)
            .multiply(BigDecimal.valueOf(basisPoints))
            .divide(BigDecimal.valueOf(10_000), 0, RoundingMode.HALF_UP)
            .longValueExact();
    }

    private static long percentageOf(long amount, int basisPoints) {
        return percentage(amount, basisPoints);
    }
}
