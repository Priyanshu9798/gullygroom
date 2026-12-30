package com.gullygroom.operations;

import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class CancellationPolicyService {

    record Policy(long id, Long shopId, long revision, int freeBeforeMinutes, long lateDeductionPaise) {}

    private final JdbcTemplate db;

    CancellationPolicyService(JdbcTemplate db) {
        this.db = db;
    }

    Policy effective(long shop) {
        return readEffective(shop, true);
    }

    Policy effectiveSnapshot(long shop) {
        return readEffective(shop, false);
    }

    private Policy readEffective(long shop, boolean lock) {
        return db.query("""
            select * from cancellation_policies where shop_id=? or shop_id is null
            order by (shop_id is not null) desc limit 1
            """ + (lock ? " for share" : ""), (rs, row) -> new Policy(rs.getLong("id"),
                rs.getObject("shop_id") == null ? null : rs.getLong("shop_id"), rs.getLong("revision"),
                rs.getInt("free_before_minutes"), rs.getLong("late_deduction_paise")), shop)
            .stream().findFirst().orElseThrow(() -> new IllegalStateException("Cancellation policy is missing."));
    }

    @Transactional(readOnly = true)
    List<Map<String, Object>> policies() {
        return db.queryForList("select id,shop_id,revision,free_before_minutes,late_deduction_paise,updated_by,updated_at from cancellation_policies order by shop_id nulls first");
    }

    @Transactional(readOnly = true)
    List<Map<String, Object>> history(Long shop, int limit) {
        return db.queryForList("""
            select id,policy_id,shop_id,revision,actor,reason,policy,recorded_at
            from cancellation_policy_history where shop_id is not distinct from ?
            order by id desc limit ?
            """, shop, Math.max(1, Math.min(100, limit)));
    }

    @Transactional
    Policy update(Long shop, int freeBefore, long lateDeduction, long actor, String reason) {
        if (shop != null && !Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from shops where id=?)", Boolean.class, shop))) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND);
        }
        Long id = db.query("select id from cancellation_policies where shop_id is not distinct from ? for update",
            rs -> rs.next() ? rs.getLong(1) : null, shop);
        long revision;
        if (id == null) {
            revision = 1;
            id = db.queryForObject("""
                insert into cancellation_policies(shop_id,revision,free_before_minutes,late_deduction_paise,updated_by)
                values(?,1,?,?,?) returning id
                """, Long.class, shop, freeBefore, lateDeduction, actor);
        } else {
            revision = db.queryForObject("select revision+1 from cancellation_policies where id=?", Long.class, id);
            db.update("""
                update cancellation_policies set revision=?,free_before_minutes=?,late_deduction_paise=?,
                  updated_by=?,updated_at=clock_timestamp() where id=?
                """, revision, freeBefore, lateDeduction, actor, id);
        }
        db.update("""
            insert into cancellation_policy_history(policy_id,shop_id,revision,actor,reason,policy)
            values(?,?,?,?,?,jsonb_build_object('freeBeforeMinutes',?,'lateDeductionPaise',?))
            """, id, shop, revision, actor, reason.trim(), freeBefore, lateDeduction);
        return new Policy(id, shop, revision, freeBefore, lateDeduction);
    }

    long refundAmount(Map<String, Object> visit, String action, java.time.Instant starts, java.time.Instant now) {
        long captured = number(visit.get("payment_amount"));
        if (captured <= 0) return 0;
        if ("stop".equals(action)) return captured;
        if ("noshow".equals(action)) return Math.min(captured, number(visit.get("commission_paise")));
        if (!"cancel".equals(action)) return 0;
        Policy policy = effective(((Number) visit.get("shop")).longValue());
        long freeSeconds = policy.freeBeforeMinutes() * 60L;
        long untilStart = java.time.Duration.between(now, starts).getSeconds();
        long deduction = untilStart >= freeSeconds ? 0 : policy.lateDeductionPaise();
        long amount = Math.max(0, captured - deduction);
        return Math.min(captured, amount);
    }

    private static long number(Object value) {
        return value instanceof Number n ? n.longValue() : 0;
    }
}
