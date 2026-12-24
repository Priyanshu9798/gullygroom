package com.gullygroom.operations;

import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
class FinancialLedger {

    private record Entry(String account, String side, long amount) {}

    private final JdbcTemplate db;

    FinancialLedger(JdbcTemplate db) {
        this.db = db;
    }

    void capture(Map<String, Object> visit, String payment, boolean late) {
        long charge = number(visit, "platform_charge_paise");
        if (charge <= 0) return;
        String mode = String.valueOf(visit.get("payment_mode"));
        var entries = new java.util.ArrayList<Entry>();
        entries.add(new Entry("PLATFORM_CASH", "DR", charge));
        if (late) {
            entries.add(new Entry("REFUND_PAYABLE", "CR", charge));
        } else {
            long fee = number(visit, "customer_fee_paise");
            long commission = number(visit, "commission_paise");
            entries.add(new Entry("CUSTOMER_FEE_REVENUE", "CR", fee));
            entries.add(new Entry("COMMISSION_REVENUE", "CR", commission));
            if ("FULL_ONLINE".equals(mode)) {
                long salon = number(visit, "salon_amount_paise");
                if (salon > 0) entries.add(new Entry("SALON_PAYABLE", "CR", salon));
            }
        }
        post("capture:" + payment, visit.get("id"), payment, late ? "LATE_CAPTURE" : "CAPTURE", charge, entries);
    }

    void refundProcessed(String reference, String payment) {
        var rows = db.queryForList("""
            select r.visit,r.amount,r.refund_basis,j.kind capture_kind,v.payment_mode,v.customer_fee_paise,
              v.commission_paise,v.salon_amount_paise
            from visit_refunds r join gg_visits v on v.id=r.visit
            left join financial_journals j on j.event_key='capture:'||r.payment
            where r.reference=? and r.payment=? and r.status='PROCESSED'
            """, reference, payment);
        if (rows.isEmpty()) return;
        Map<String, Object> row = rows.getFirst();
        long amount = number(row, "amount");
        var entries = new java.util.ArrayList<Entry>();
        long remaining = amount;
        if ("LATE_CAPTURE".equals(row.get("capture_kind"))) {
            entries.add(new Entry("REFUND_PAYABLE", "DR", amount));
            remaining = 0;
        } else if ("CAPTURE".equals(row.get("capture_kind"))) {
            if ("NO_SHOW_COMMISSION".equals(row.get("refund_basis"))) {
                long commission = Math.min(remaining, number(row, "commission_paise"));
                if (commission > 0) entries.add(new Entry("COMMISSION_REVENUE", "DR", commission));
                remaining -= commission;
            } else {
                long fee = Math.min(remaining, number(row, "customer_fee_paise"));
                if (fee > 0) entries.add(new Entry("CUSTOMER_FEE_REVENUE", "DR", fee));
                remaining -= fee;
            }
            if (!"NO_SHOW_COMMISSION".equals(row.get("refund_basis"))) {
                long commission = Math.min(remaining, number(row, "commission_paise"));
                if (commission > 0) entries.add(new Entry("COMMISSION_REVENUE", "DR", commission));
                remaining -= commission;
                if ("FULL_ONLINE".equals(row.get("payment_mode"))) {
                    long salon = Math.min(remaining, number(row, "salon_amount_paise"));
                    if (salon > 0) entries.add(new Entry("SALON_PAYABLE", "DR", salon));
                    remaining -= salon;
                }
            }
        }
        if (remaining > 0) entries.add(new Entry("REFUND_EXPENSE", "DR", remaining));
        entries.add(new Entry("PLATFORM_CASH", "CR", amount));
        post("refund:" + reference, row.get("visit"), payment, "REFUND", amount, entries);
    }

    private void post(String event, Object visit, String payment, String kind, long amount, java.util.List<Entry> entries) {
        Long id = db.query("""
            insert into financial_journals(event_key,visit,payment,kind,amount_paise)
            values(?,?,?,?,?) on conflict(event_key) do nothing returning id
            """, rs -> rs.next() ? rs.getLong(1) : null, event, visit, payment, kind, amount);
        if (id == null) return;
        for (Entry entry : entries) {
            if (entry.amount() <= 0) continue;
            db.update("insert into financial_entries(journal_id,account,side,amount_paise) values(?,?,?,?)",
                id, entry.account(), entry.side(), entry.amount());
        }
    }

    private static long number(Map<String, Object> row, String field) {
        Object value = row.get(field);
        return value instanceof Number number ? number.longValue() : 0;
    }
}
