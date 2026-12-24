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

    VisitPayments(SalonAccess a, RazorpayGateway gateway, ObjectMapper mapper, FinancialLedger ledger) {
        this.a = a;
        this.gateway = gateway;
        this.mapper = mapper;
        this.ledger = ledger;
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
        return Map.of("received", record(v, payment));
    }

    @PostMapping("/webhook")
    public Object webhook(
        @RequestBody byte[] raw,
        @RequestHeader("X-Razorpay-Signature") String signature
    ) throws NoSuchAlgorithmException {
        if (
            gateway.key == null ||
            !gateway.key.startsWith("rzp_test_") ||
            raw.length > 262144 ||
            !RazorpayGateway.valid(gateway.hook, raw, signature)
        ) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        var event = mapper.readTree(raw);
        String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw));
        if (
            a.db.update("insert into visit_webhooks(digest) values(?) on conflict do nothing", digest) == 0
        ) return Map.of("duplicate", true);
        var payload = event.path("payload");
        var entity = payload.path("payment").path("entity");
        if (event.path("event").asString("").startsWith("refund.")) {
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
