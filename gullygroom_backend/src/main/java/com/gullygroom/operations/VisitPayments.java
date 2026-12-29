package com.gullygroom.operations;

import static com.gullygroom.operations.Allocation.check;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

@RestController
@RequestMapping("/api/v1/visits")
@Transactional
class VisitPayments {

    final SalonAccess a;
    final RazorpayGateway gateway;
    final ObjectMapper mapper;
    final FinancialLedger ledger;
    final OperationalMetrics metrics;

    VisitPayments(SalonAccess a, RazorpayGateway gateway, ObjectMapper mapper, FinancialLedger ledger) {
        this(a, gateway, mapper, ledger, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    VisitPayments(SalonAccess a, RazorpayGateway gateway, ObjectMapper mapper, FinancialLedger ledger,
            OperationalMetrics metrics) {
        this.a = a;
        this.gateway = gateway;
        this.mapper = mapper;
        this.ledger = ledger;
        this.metrics = metrics;
    }

    Object order(Map<String, Object> v) {
        UUID id = (UUID) v.get("id");
        int fee = (int) v.get("token");
        String order = (String) v.get("gateway_order");
        if (order == null) {
            var data = gateway.create(id, fee);
            order = (String) data.get("id");
            check(
                order != null &&
                    order.matches("order_[A-Za-z0-9]+") &&
                    "INR".equals(data.get("currency")) &&
                    ("" + fee).equals(String.valueOf(data.get("amount")))
            );
            a.db.update("update gg_visits set gateway_order=? where id=?", order, id);
        }
        return Map.of("key", gateway.key, "order_id", order, "amount", fee, "currency", "INR");
    }

    record Callback(String razorpay_order_id, String razorpay_payment_id, String razorpay_signature) {}

    @PostMapping("/{id}/verify")
    public Object verify(@PathVariable UUID id, @RequestBody Callback cb) {
        var v = a.one("select * from gg_visits where id=? and customer=? for update", id, a.customer());
        String order = (String) v.get("gateway_order");
        String pid = cb.razorpay_payment_id;
        check(
            order != null &&
                order.equals(cb.razorpay_order_id) &&
                pid != null &&
                pid.matches("pay_[A-Za-z0-9]+") &&
                RazorpayGateway.valid(
                    gateway.secret,
                    (order + "|" + pid).getBytes(StandardCharsets.UTF_8),
                    cb.razorpay_signature
                )
        );
        var payment = gateway.fetch(pid);
        check(pid.equals(payment.get("id")));
        boolean confirmed = record(v, payment);
        if (metrics != null) metrics.paymentVerification(confirmed);
        return Map.of("received", confirmed);
    }

    @PostMapping("/webhook")
    public Object webhook(
        @RequestBody byte[] raw,
        @RequestHeader("X-Razorpay-Signature") String signature,
        @RequestHeader(value="X-Razorpay-Event-Id", required=false) String eventId
    ) throws NoSuchAlgorithmException {
        if (
            gateway.key == null ||
            !gateway.key.startsWith("rzp_test_") ||
            raw.length > 262144 ||
            !RazorpayGateway.valid(gateway.hook, raw, signature)
        ) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        var event = mapper.readTree(raw);
        String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw));
        String normalizedEventId = eventId == null || eventId.isBlank() ? null : eventId.strip();
        if (normalizedEventId != null && (normalizedEventId.length() > 200 || !normalizedEventId.matches("[A-Za-z0-9_:-]+")))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid event id");
        if (a.db.update("insert into visit_webhooks(digest,event_id) values(?,?) on conflict do nothing", digest, normalizedEventId) == 0)
            return Map.of("duplicate", true);
        var payload = event.path("payload");
        var entity = payload.path("payment").path("entity");
        String eventType = event.path("event").asString("");
        if (eventType.startsWith("payment.dispute.")) {
            var dispute = payload.path("dispute").path("entity");
            String disputeId = dispute.path("id").asString("");
            String paymentId = dispute.path("payment_id").asString("");
            String status = dispute.path("status").asString("").toUpperCase(Locale.ROOT);
            String mapped = switch (status) {
                case "CREATED", "OPEN" -> "OPEN";
                case "UNDER_REVIEW" -> "UNDER_REVIEW";
                case "ACTION_REQUIRED" -> "ACTION_REQUIRED";
                case "WON" -> "WON";
                case "LOST" -> "LOST";
                case "CLOSED" -> "CLOSED";
                default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported dispute status");
            };
            var linked = a.db.queryForList("select visit from visit_attempts where payment=? and status='CAPTURED'", paymentId);
            if (!disputeId.matches("dsp_[A-Za-z0-9]+") || linked.isEmpty() || dispute.path("amount").asLong() <= 0)
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid dispute payload");
            UUID visit = (UUID) linked.getFirst().get("visit");
            a.db.update("""
                insert into payment_disputes(provider_id,payment,visit,amount_paise,currency,status,respond_by)
                values(?,?,?,?,?,?,nullif(?, '')::timestamptz)
                on conflict(provider_id) do update set amount_paise=excluded.amount_paise,currency=excluded.currency,
                  status=excluded.status,respond_by=excluded.respond_by,updated=now()
                """, disputeId, paymentId, visit, dispute.path("amount").asLong(), dispute.path("currency").asString("INR"), mapped,
                dispute.path("respond_by").asString(""));
            a.db.update("insert into payment_dispute_events(provider_id,event_id,status) values(?,?,?) on conflict(event_id) do nothing",
                disputeId, normalizedEventId == null ? digest : normalizedEventId, mapped);
        } else if (eventType.startsWith("transfer.") || eventType.startsWith("settlement.")) {
            var transfer = payload.path("transfer").path("entity");
            String transferId = transfer.path("id").asString("");
            String reference = transfer.path("source").asString(transfer.path("recipient_settlement_id").asString(""));
            String mapped = eventType.endsWith("processed") ? "SETTLED" : eventType.endsWith("failed") ? "FAILED" : null;
            if (mapped != null) {
                var rows = reference.matches("[0-9a-fA-F-]{36}")
                    ? a.db.queryForList("select visit from settlement_items where visit=? or payment=?", UUID.fromString(reference), reference)
                    : a.db.queryForList("select visit from settlement_items where payment=?", reference);
                if (!rows.isEmpty()) {
                    UUID visit = (UUID) rows.getFirst().get("visit");
                    int changed = a.db.update("update settlement_items set status=?,transfer_id=nullif(?,''),failure_code=nullif(?,''),updated=now() where visit=? and status in ('QUEUED','PROCESSING','ELIGIBLE')",
                        mapped, transferId, transfer.path("failure_reason").asString(""), visit);
                    if (changed == 1) a.db.update("insert into settlement_events(visit,event_id,event_type,transfer_id,detail) values(?,?,?,?,?) on conflict(event_id) do nothing",
                        visit, normalizedEventId == null ? digest : normalizedEventId, eventType, transferId, transfer.path("failure_reason").asString(""));
                }
            }
        } else if (eventType.startsWith("refund.")) {
            var refund = payload.path("refund").path("entity");
            a.db.update(
                "update visit_refunds set status=?,updated=now() where reference=? and payment=? and status<>'PROCESSED' and status<>? and amount=? and ? in ('PROCESSED','FAILED')",
                refund.path("status").asString("").toUpperCase(Locale.ROOT),
                refund.path("id").asString(""),
                refund.path("payment_id").asString(""),
                refund.path("status").asString("").toUpperCase(Locale.ROOT),
                refund.path("amount").asInt(),
                refund.path("status").asString("").toUpperCase(Locale.ROOT)
            );
            ledger.refundProcessed(refund.path("id").asString(""), refund.path("payment_id").asString(""));
        } else if (entity.isObject()) {
            var v = a.one(
                "select * from gg_visits where gateway_order=? for update",
                entity.path("order_id").asString("")
            );
            record(v, mapper.treeToValue(entity, Map.class));
        }
        return Map.of("ok", true);
    }

    Object webhook(byte[] raw, String signature) throws NoSuchAlgorithmException {
        return webhook(raw, signature, null);
    }

    Object sync(Map<String, Object> v) {
        String order = (String) v.get("gateway_order");
        check(order != null);
        boolean received = v.get("payment") != null;
        for (var row : gateway.payments(order))
            if (row instanceof Map<?, ?> p) received |= record(
                a.one("select * from gg_visits where id=? for update", v.get("id")),
                p
            );
        return Map.of("received", received);
    }

    boolean record(Map<String, Object> v, Map<?, ?> p) {
        String order = (String) v.get("gateway_order");
        int amount = (int) v.get("token");
        UUID id = (UUID) v.get("id");
        check(
            order != null &&
                order.equals(p.get("order_id")) &&
                p.get("id") instanceof String pid &&
                pid.matches("pay_[A-Za-z0-9]+")
        );
        String payment = (String) p.get("id");
        boolean valid = Visits.captured(p, order, amount);
        String status = valid ? "CAPTURED" : "failed".equals(p.get("status")) ? "FAILED" : "REVIEW";
        check(!a.exists("select 1 from visit_attempts where payment=? and visit<>?", payment, id));
        a.db.update(
            "insert into visit_attempts(payment,visit,status,amount) values(?,?,?,?) on conflict(payment) do update set status=excluded.status,updated=now() where visit_attempts.status<>'CAPTURED' and visit_attempts.status<>excluded.status and visit_attempts.visit=excluded.visit",
            payment,
            id,
            status,
            p.get("amount") instanceof Number n ? n.intValue() : null
        );
        if (!valid) return false;
        if (payment.equals(v.get("payment"))) {
            ledger.capture(v, payment, false);
            return true;
        }
        int confirmed = a.db.update(
            "update gg_visits set state='CONFIRMED',payment=?,actor=null,reason='Payment verified' where id=? and state='PAY' and payment is null and deadline>clock_timestamp()",
            payment,
            id
        );
        if (confirmed == 1) {
            ledger.capture(v, payment, false);
        } else {
            a.db.update(
                "update gg_visits set state='EXPIRED',actor=null,reason='Late payment' where id=? and state='PAY' and deadline<=clock_timestamp()",
                id
            );
            a.db.update(
                "insert into visit_refunds(payment,visit,amount,status,reason) values(?,?,?,'QUEUED','Duplicate or late capture') on conflict do nothing",
                payment,
                id,
                amount
            );
            ledger.capture(v, payment, true);
        }
        return confirmed == 1;
    }
}
