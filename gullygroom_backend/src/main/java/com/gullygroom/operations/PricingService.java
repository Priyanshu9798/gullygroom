package com.gullygroom.operations;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class PricingService {

    private final JdbcTemplate db;

    @Value("${PAYMENTS_FULL_ONLINE_ENABLED:false}")
    boolean fullOnlineEnabled;

    PricingService(JdbcTemplate db) {
        this.db = db;
    }

    PricingEngine.Policy effective(long shop) {
        return db.query(
                "select * from pricing_policies where shop_id=? or shop_id is null " +
                    "order by (shop_id is not null) desc limit 1 for share",
                (rs, row) -> policy(
                    rs.getLong("id"),
                    rs.getObject("shop_id") == null ? null : rs.getLong("shop_id"),
                    rs.getLong("revision"),
                    rs.getString("model"),
                    rs.getString("payment_mode"),
                    rs.getLong("customer_fee_paise"),
                    rs.getLong("commission_minimum_paise"),
                    rs.getInt("commission_rate_bps"),
                    rs.getLong("combined_minimum_paise"),
                    rs.getInt("customer_allocation_bps"),
                    rs.getLong("minimum_service_paise")
                ),
                shop
            )
            .stream()
            .findFirst()
            .orElseThrow(() -> new IllegalStateException("The global pricing policy is missing."));
    }

    PricingEngine.Breakdown calculate(long shop, BigDecimal amount, boolean walkIn) {
        return calculate(effective(shop), amount, walkIn);
    }

    PricingEngine.Breakdown calculate(PricingEngine.Policy policy, BigDecimal amount, boolean walkIn) {
        if (!walkIn && policy.paymentMode() == PricingEngine.PaymentMode.FULL_ONLINE && !fullOnlineEnabled) {
            throw new ResponseStatusException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "Full-online payment is disabled until marketplace settlement eligibility is verified."
            );
        }
        return PricingEngine.calculate(policy, amount, walkIn);
    }

    record IntroductoryEligibility(boolean firstCustomerBooking, boolean salonActive, long reserved) {}

    IntroductoryEligibility introductoryEligibility(long shop, long customer) {
        SlotTrace.query("eligibility_lock", () -> db.queryForObject("select id from shops where id=? for update",Long.class,shop));
        return introductoryEligibilityAfterLock(shop,customer);
    }

    // Slot previews have no reservation side effect. The hold path above still serializes
    // waiver decisions against the shop row before it writes the pricing snapshot.
    IntroductoryEligibility introductoryEligibilityPreview(long shop, long customer) {
        var row=SlotTrace.query("eligibility_preview", () -> db.queryForMap("""
            select
              not exists(select 1 from gg_visits v where v.customer=?
                and v.state not in ('EXPIRED','DECLINED','CANCELLED')) first_customer_booking,
              (s.introduction_started_at>now()-interval '30 days') salon_active,
              case when s.introduction_started_at>now()-interval '30 days' then
                (select count(*) from gg_visits v where v.shop=s.id
                  and v.pricing_salon_commission_waived
                  and v.state in ('PAY','REQUESTED','CONFIRMED','CHECKED_IN','IN_PROGRESS','DONE'))
              else 0 end reserved
            from shops s where s.id=?
            """,customer,shop));
        return new IntroductoryEligibility(Boolean.TRUE.equals(row.get("first_customer_booking")),
            Boolean.TRUE.equals(row.get("salon_active")),((Number)row.get("reserved")).longValue());
    }

    private IntroductoryEligibility introductoryEligibilityAfterLock(long shop, long customer) {
        boolean firstCustomerBooking=SlotTrace.query("customer_eligibility", () -> db.queryForObject(
            "select not exists(select 1 from gg_visits where customer=? and state not in ('EXPIRED','DECLINED','CANCELLED'))",Boolean.class,customer));
        var salon=SlotTrace.query("salon_eligibility", () -> db.queryForMap("select introduction_started_at, introduction_started_at>now()-interval '30 days' active from shops where id=?",shop));
        long reserved=0;
        if (Boolean.TRUE.equals(salon.get("active"))) {
            reserved=SlotTrace.query("waiver_reservations", () -> db.queryForObject("""
                select count(*) from gg_visits where shop=? and pricing_salon_commission_waived
                  and state in ('PAY','REQUESTED','CONFIRMED','CHECKED_IN','IN_PROGRESS','DONE')
                """,Long.class,shop));
        }
        return new IntroductoryEligibility(firstCustomerBooking,Boolean.TRUE.equals(salon.get("active")),reserved);
    }

    PricingEngine.Breakdown introductoryWaivers(long shop, long customer, PricingEngine.Breakdown quote) {
        if ("WALK_IN".equals(quote.paymentMode())) return quote;
        return introductoryWaivers(quote,introductoryEligibility(shop,customer));
    }

    PricingEngine.Breakdown introductoryWaivers(PricingEngine.Breakdown quote, IntroductoryEligibility eligibility) {
        if ("WALK_IN".equals(quote.paymentMode())) return quote;
        PricingEngine.Breakdown result=eligibility.firstCustomerBooking() ? quote.waiveCustomerFee() : quote;
        if (eligibility.salonActive() && eligibility.reserved()<20) result=result.waiveSalonCommission();
        return result;
    }

    @Transactional(readOnly = true)
    List<PricingEngine.Policy> list() {
        return db.query(
            "select * from pricing_policies order by shop_id nulls first",
            (rs, row) -> policy(
                rs.getLong("id"),
                rs.getObject("shop_id") == null ? null : rs.getLong("shop_id"),
                rs.getLong("revision"),
                rs.getString("model"),
                rs.getString("payment_mode"),
                rs.getLong("customer_fee_paise"),
                rs.getLong("commission_minimum_paise"),
                rs.getInt("commission_rate_bps"),
                rs.getLong("combined_minimum_paise"),
                rs.getInt("customer_allocation_bps"),
                rs.getLong("minimum_service_paise")
            )
        );
    }

    @Transactional
    PricingEngine.Policy update(Long shop, long actor, PricingAdminController.Update input) {
        if (shop == null) {
            db.queryForObject("select id from pricing_policies where shop_id is null for update", Long.class);
        } else {
            if (db.queryForList("select id from shops where id=? for update", shop).isEmpty()) {
                throw new AccessDeniedException("Salon is unavailable.");
            }
            db.queryForList("select id from pricing_policies where shop_id=? for update", shop);
        }

        Long id = db.query(
                "select id from pricing_policies where shop_id is not distinct from ?",
                rs -> rs.next() ? rs.getLong(1) : null,
                shop
            );
        long revision = id == null ? 1 : db.queryForObject(
            "select revision from pricing_policies where id=?",
            Long.class,
            id
        ) + 1;
        if (input.expectedRevision()!=null && input.expectedRevision()!=revision-1) {
            throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.CONFLICT,"Pricing policy changed. Refresh and retry.");
        }
        if (id == null) {
            id = db.queryForObject(
                """
                insert into pricing_policies(shop_id,revision,model,payment_mode,customer_fee_paise,
                    commission_minimum_paise,commission_rate_bps,combined_minimum_paise,
                    customer_allocation_bps,minimum_service_paise,updated_by)
                values(?,1,?,?,?,?,?,?,?,?,?) returning id
                """,
                Long.class,
                shop,
                input.model().name(),
                input.paymentMode().name(),
                input.customerFeePaise(),
                input.commissionMinimumPaise(),
                input.commissionRateBps(),
                input.combinedMinimumPaise(),
                input.customerAllocationBps(),
                input.minimumServicePaise(),
                actor
            );
        } else {
            db.update(
                """
                update pricing_policies set revision=?,model=?,payment_mode=?,customer_fee_paise=?,
                    commission_minimum_paise=?,commission_rate_bps=?,combined_minimum_paise=?,
                    customer_allocation_bps=?,minimum_service_paise=?,updated_by=?,updated_at=clock_timestamp()
                where id=?
                """,
                revision,
                input.model().name(),
                input.paymentMode().name(),
                input.customerFeePaise(),
                input.commissionMinimumPaise(),
                input.commissionRateBps(),
                input.combinedMinimumPaise(),
                input.customerAllocationBps(),
                input.minimumServicePaise(),
                actor,
                id
            );
        }
        PricingEngine.Policy saved = db.queryForObject(
            "select * from pricing_policies where id=?",
            (rs, row) -> policy(
                rs.getLong("id"),
                rs.getObject("shop_id") == null ? null : rs.getLong("shop_id"),
                rs.getLong("revision"),
                rs.getString("model"),
                rs.getString("payment_mode"),
                rs.getLong("customer_fee_paise"),
                rs.getLong("commission_minimum_paise"),
                rs.getInt("commission_rate_bps"),
                rs.getLong("combined_minimum_paise"),
                rs.getInt("customer_allocation_bps"),
                rs.getLong("minimum_service_paise")
            ),
            id
        );
        String snapshot = "{" +
            "\"model\":\"" + saved.model() + "\"," +
            "\"paymentMode\":\"" + saved.paymentMode() + "\"," +
            "\"customerFeePaise\":" + saved.customerFeePaise() + "," +
            "\"commissionMinimumPaise\":" + saved.commissionMinimumPaise() + "," +
            "\"commissionRateBps\":" + saved.commissionRateBps() + "," +
            "\"combinedMinimumPaise\":" + saved.combinedMinimumPaise() + "," +
            "\"customerAllocationBps\":" + saved.customerAllocationBps() + "," +
            "\"minimumServicePaise\":" + saved.minimumServicePaise() + "}";
        db.update(
            "insert into pricing_policy_history(policy_id,shop_id,revision,actor,reason,policy) values(?,?,?,?,?,?::jsonb)",
            saved.id(),
            saved.shopId(),
            saved.revision(),
            actor,
            input.reason().trim(),
            snapshot
        );
        return saved;
    }

    @Transactional(readOnly = true)
    List<Map<String, Object>> history(Long shop, int limit) {
        int size = Math.max(1, Math.min(100, limit));
        return db.queryForList(
            "select seq,policy_id,shop_id,revision,actor,reason,policy,recorded_at from pricing_policy_history " +
                "where shop_id is not distinct from ? order by seq desc limit ?",
            shop,
            size
        );
    }

    static PricingEngine.Policy policy(
        long id,
        Long shopId,
        long revision,
        String model,
        String paymentMode,
        long fee,
        long commissionMinimum,
        int commissionRate,
        long combinedMinimum,
        int customerAllocation,
        long minimumService
    ) {
        return new PricingEngine.Policy(
            id,
            shopId,
            revision,
            PricingEngine.Model.valueOf(model),
            PricingEngine.PaymentMode.valueOf(paymentMode),
            fee,
            commissionMinimum,
            commissionRate,
            combinedMinimum,
            customerAllocation,
            minimumService
        );
    }
}
