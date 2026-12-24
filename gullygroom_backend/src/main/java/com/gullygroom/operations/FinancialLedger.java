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
            select r.visit,r.amount,
              exists(select 1 from financial_journals j where j.event_key='capture:'||r.payment) captured
            from visit_refunds r where r.reference=? and r.payment=? and r.status='PROCESSED'
            """, reference, payment);
        if (rows.isEmpty()) return;
        Map<String, Object> row = rows.getFirst();
        long amount = number(row, "amount");
        String debit = Boolean.TRUE.equals(row.get("captured")) ? "REFUND_PAYABLE" : "REFUND_EXPENSE";
        post("refund:" + reference, row.get("visit"), payment, "REFUND", amount,
            java.util.List.of(new Entry(debit, "DR", amount), new Entry("PLATFORM_CASH", "CR", amount)));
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
