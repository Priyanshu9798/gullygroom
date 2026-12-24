package com.gullygroom.operations;

import com.gullygroom.operations.Allocation.*;
import com.gullygroom.common.exception.ConflictException;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@org.springframework.stereotype.Service
class VisitActions {

    private final SalonAccess a;
    private final Allocation availability;
    private final Clock clock;
    private final VisitPayments payments;
    private final CancellationPolicyService cancellations;
    private final FinancialLedger ledger;
    private final VisitCheckinOtp checkinOtp;
    private final CustomerReferrals referrals;
    private final OfferCampaigns offers;
    private final SalonReferrals salonReferrals;
    private final SalonOffers salonOffers;

    @org.springframework.beans.factory.annotation.Autowired
    VisitActions(SalonAccess a, Allocation availability, Clock clock, VisitPayments payments,
        CancellationPolicyService cancellations, FinancialLedger ledger, VisitCheckinOtp checkinOtp, CustomerReferrals referrals,
        OfferCampaigns offers, SalonReferrals salonReferrals, SalonOffers salonOffers) {
        this.a = a;
        this.availability = availability;
        this.clock = clock;
        this.payments = payments;
        this.cancellations = cancellations;
        this.ledger = ledger;
        this.checkinOtp = checkinOtp;
        this.referrals=referrals;
        this.offers=offers;
        this.salonReferrals=salonReferrals;
        this.salonOffers=salonOffers;
    }

    VisitActions(SalonAccess a, Allocation availability, Clock clock, VisitPayments payments,
        CancellationPolicyService cancellations, FinancialLedger ledger, VisitCheckinOtp checkinOtp, CustomerReferrals referrals,
        OfferCampaigns offers, SalonReferrals salonReferrals) {
        this(a,availability,clock,payments,cancellations,ledger,checkinOtp,referrals,offers,salonReferrals,new SalonOffers(a.db));
    }

    private static void require(boolean ok) {
        Allocation.check(ok);
    }

    Object apply(UUID id, String action, Visits.Decision body, int payMinutes) {
        var v = a.one("select * from gg_visits where id=? for update", id);
        long shop = (long) v.get("shop");
        long actor = a.actor();
        boolean attendance = Set.of("checkin", "start", "finish", "delay").contains(action);
        boolean assigned =
            attendance &&
            a.exists(
                "select 1 from shop_staff t join users u on u.id=t.user_id where t.shop_id=? and t.id=? and u.id=? and u.account_status='ACTIVE' and t.status='ACTIVE'",
                shop,
                v.get("staff"),
                actor
            );
        if (
            !assigned &&
            (attendance || Set.of("approve", "decline", "stop", "noshow", "propose").contains(action))
        ) a.owner(shop);
        else if (
            !assigned && !Objects.equals(v.get("customer"), a.customer())
        ) throw new AccessDeniedException("Appointment unavailable");
        String state = (String) v.get("state");
        boolean pending = Set.of("REQUESTED", "PAY").contains(state);
        Instant now = clock.instant(),
            start = ((Timestamp) v.get("starts")).toInstant();
        boolean fresh = ((Timestamp) v.get("deadline")).toInstant().isAfter(now);
        String reason =
            !Set.of("decline", "stop", "cancel", "propose").contains(action) ||
            body == null ||
            body.reason() == null
                ? action
                : body.reason().strip();
        require(reason.length() <= 300);
        if (!attendance && !action.equals("noshow")) require(v.get("group_id") == null);
        if (Set.of("reschedule", "propose", "acceptProposal").contains(action)) require(
            !a.exists("select 1 from gg_visits where group_id=?", id)
        );
        if (action.equals("order")) {
            require(state.equals("PAY") && fresh);
            return payments.order(v);
        }
        if (action.equals("delay")) {
            require(
                Set.of("CHECKED_IN", "IN_PROGRESS", "CONFIRMED").contains(state) &&
                    body != null &&
                    body.time() != null &&
                    body.time().isAfter(((Timestamp) v.get("finishes")).toInstant()) &&
                    body.time().isBefore(start.plusSeconds(86400))
            );
            Timestamp estimate = Timestamp.from(body.time());
            boolean impact = a.exists(
                "select 1 from gg_visits where id<>? and (staff=? or chair=?) and starts>=? and starts<? and state not in ('EXPIRED','DONE','DECLINED','CANCELLED','NO_SHOW')",
                id,
                v.get("staff"),
                v.get("chair"),
                v.get("released"),
                Timestamp.from(
                    body
                        .time()
                        .plus(
                            Duration.between(
                                ((Timestamp) v.get("finishes")).toInstant(),
                                ((Timestamp) v.get("released")).toInstant()
                            )
                        )
                )
            );
            a.db.update(
                "update gg_visits set estimate=?,reason=?,actor=? where id=?",
                estimate,
                impact ? "Delay affects next appointment" : "Delay reported",
                actor,
                id
            );
            return Map.of("impact", impact);
        }
        if (action.equals("sync")) return payments.sync(v);
        if (action.equals("reschedule") || action.equals("acceptProposal")) {
            require("ONLINE".equals(v.get("source")));
            require(
                start.isAfter(now) && (state.equals("CONFIRMED") || (state.equals("REQUESTED") && fresh))
            );
            Instant target =
                action.equals("acceptProposal") && v.get("proposed") instanceof Timestamp proposed
                    ? proposed.toInstant()
                    : body == null
                      ? null
                      : body.time();
            require(target != null && (!action.equals("acceptProposal") || v.get("proposed") != null));
            a.one("select id from shops where id=? for update", shop);
            var services = a.db.queryForList(
                "select service from visit_items where visit=? order by position",
                Long.class,
                id
            );
            var q = availability.quote(
                new Pick(shop, (long) v.get("staff"), 0, services, Mode.SPECIFIC, target),
                actor,
                id,
                false
            );
            require(
                q.price().compareTo((BigDecimal) v.get("price")) == 0 &&
                    Duration.between(start, ((Timestamp) v.get("released")).toInstant()).equals(
                        Duration.between(target, q.release())
                    )
            );
            a.db.update(
                "update gg_visits set starts=?,finishes=?,released=?,chair=?,proposed=null,actor=?,reason=?,deadline=least(deadline,?) where id=?",
                Timestamp.from(target),
                Timestamp.from(q.completion()),
                Timestamp.from(q.release()),
                q.pick().chair(),
                actor,
                reason,
                Timestamp.from(target),
                id
            );
            return Map.of("state", state);
        }
        if (action.equals("propose") || action.equals("rejectProposal")) {
            require(state.equals("CONFIRMED") || (state.equals("REQUESTED") && fresh));
            require("ONLINE".equals(v.get("source")) && start.isAfter(now));
            boolean propose = action.equals("propose");
            require(
                propose
                    ? body != null && body.time() != null && body.time().isAfter(now)
                    : v.get("proposed") != null
            );
            a.db.update(
                "update gg_visits set proposed=?,actor=?,reason=? where id=?",
                propose ? Timestamp.from(body.time()) : null,
                actor,
                reason,
                id
            );
            return Map.of("state", state);
        }
        String next = switch (action) {
            case "approve" -> {
                require(state.equals("REQUESTED") && fresh);
                yield ((Number)v.get("token")).intValue()==0 ? "CONFIRMED" : "PAY";
            }
            case "decline" -> {
                require(state.equals("REQUESTED") && fresh && !reason.isBlank());
                yield "DECLINED";
            }
            case "stop", "cancel" -> {
                require(((pending && fresh) || state.equals("CONFIRMED")) && start.isAfter(now));
                yield "CANCELLED";
            }
            case "checkin" -> {
                require(state.equals("CONFIRMED") && !now.isBefore(start.minusSeconds(1800)));
                if(v.get("customer")!=null) require(body != null && checkinOtp.verify(id, body.otp()));
                yield "CHECKED_IN";
            }
            case "start" -> {
                require(state.equals("CHECKED_IN") && !now.isBefore(start));
                yield "IN_PROGRESS";
            }
            case "finish" -> {
                require(state.equals("IN_PROGRESS"));
                yield "DONE";
            }
            case "noshow" -> {
                require(
                    state.equals("CONFIRMED") &&
                        !now.isBefore(
                            start.plusSeconds(
                                60L *
                                    a.db.queryForObject(
                                        "select grace_minutes from shops where id=?",
                                        Integer.class,
                                        shop
                                    )
                            )
                        )
                );
                yield "NO_SHOW";
            }
            default -> throw new AccessDeniedException("Invalid action");
        };
        try {
            a.db.update(
                "update gg_visits set state=?,actor=?,reason=?,proposed=null,deadline=case when ?='PAY' then least(starts,clock_timestamp()+? * interval '1 minute') else deadline end where id=?",
                next,
                actor,
                reason,
                next,
                payMinutes,
                id
            );
        } catch (org.springframework.dao.DataIntegrityViolationException collision) {
            if (next.equals("IN_PROGRESS")) {
                throw new ConflictException("This staff member or chair is already serving another customer.");
            }
            throw collision;
        }
        if ((next.equals("CANCELLED") || next.equals("NO_SHOW")) && v.get("payment") != null) {
            var captured = a.db.queryForList(
                "select amount from visit_attempts where payment=? and visit=? and status='CAPTURED'",
                v.get("payment"), id);
            if (!captured.isEmpty()) {
                var refundVisit = new HashMap<String, Object>(v);
                refundVisit.put("payment_amount", captured.getFirst().get("amount"));
                var policy = cancellations.effective(shop);
                long refundAmount = cancellations.refundAmount(refundVisit, action, start, now);
                if (refundAmount > 0) a.db.update("""
                    insert into visit_refunds(payment,visit,amount,status,reason,policy_revision,refund_basis,requested_by)
                    values(?,?,?,'QUEUED',?,?,?,?) on conflict(payment) do nothing
                    """, v.get("payment"), id, refundAmount, reason, policy.revision(),
                    next.equals("NO_SHOW") ? "NO_SHOW_COMMISSION" : "CANCELLATION", actor);
            }
        }
        if (next.equals("DONE")) {
            ledger.recognizeServiceCompletion(v);
            referrals.completedVisit(id);
            if("ONLINE".equals(v.get("source"))) salonReferrals.completed(id);
            offers.complete(id);
            salonOffers.complete(id);
        }
        if (next.equals("NO_SHOW")) ledger.recognizeNoShowFee(v);
        if (Set.of("CANCELLED","NO_SHOW","DECLINED").contains(next)) offers.release(id);
        if (Set.of("CANCELLED","NO_SHOW","DECLINED").contains(next)) salonOffers.release(id);
        return Map.of("state", next);
    }
}
