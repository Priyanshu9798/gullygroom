package com.gullygroom.operations;

import com.gullygroom.notification.EmailSender;
import com.gullygroom.notification.GullyGroomEmailTemplates;
import com.gullygroom.notification.GullyGroomEmailTemplates.Detail;
import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Bounded communication snapshot; never changes financial state. */
@Component
class SettlementDigestWorker {
    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private final JdbcTemplate db;
    private final EmailSender email;
    private final OperationalMetrics metrics;
    @Value("${BOOKING_EMAIL_ENABLED:false}") boolean enabled;
    @Value("${BOOKING_SITE_URL:https://gullygroom.anonymouschat.online}") String site;

    SettlementDigestWorker(JdbcTemplate db, EmailSender email) {
        this(db, email, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    SettlementDigestWorker(JdbcTemplate db, EmailSender email, OperationalMetrics metrics) {
        this.db=db;
        this.email=email;
        this.metrics=metrics;
    }

    @Scheduled(fixedDelayString="${SETTLEMENT_DIGEST_POLL_MS:900000}")
    void run() {
        if (metrics == null) runWork(); else metrics.job("settlement_digest", this::runWork);
    }

    private void runWork() {
        ZonedDateTime now=ZonedDateTime.now(ZONE);
        LocalDate enabledFrom=db.queryForObject(
            "select enabled_from from settlement_digest_control where singleton=true",Date.class).toLocalDate();
        // Catch up at most three prior local days, never before feature activation.
        for (int daysAgo=1;daysAgo<=3;daysAgo++) {
            LocalDate day=now.toLocalDate().minusDays(daysAgo);
            if (day.isBefore(enabledFrom) || (daysAgo==1 && now.toLocalTime().isBefore(LocalTime.of(9,0)))) continue;
            generate(day);
        }
        if (!enabled) return;
        recoverExpiredClaims();
        for (int i=0;i<20 && deliverOne();i++) { /* bounded delivery */ }
    }

    int recoverExpiredClaims() {
        int recovered = db.update("""
            update settlement_digest set delivery='REVIEW',claim=null,
              delivery_reason='LEASE_EXPIRED'
            where delivery='SENDING' and retry_at<=now()
            """);
        if (metrics != null) metrics.delivery("settlement_digest", "review", recovered);
        return recovered;
    }

    void generate(LocalDate day) {
        ZonedDateTime from=day.atStartOfDay(ZONE);
        ZonedDateTime to=day.plusDays(1).atStartOfDay(ZONE);
        // One reporting-day window per call; run() bounds catch-up after interruptions.
        db.update(
            "insert into settlement_digest(recipient,shop,report_day,completed_count,completed_paise,"
                +"processing_count,processing_paise,failed_count,reversed_count)"
                +" select s.owner_user_id,v.shop,?,"
                +" count(*) filter(where x.status='SETTLED'),"
                +" coalesce(sum(x.amount_paise) filter(where x.status='SETTLED'),0),"
                +" count(*) filter(where x.status in ('ELIGIBLE','QUEUED','PROCESSING')),"
                +" coalesce(sum(x.amount_paise) filter(where x.status in ('ELIGIBLE','QUEUED','PROCESSING')),0),"
                +" count(*) filter(where x.status='FAILED'),"
                +" count(*) filter(where x.status='REVERSED')"
                +" from settlement_items x join gg_visits v on v.id=x.visit"
                +" join shops s on s.id=v.shop join users u on u.id=s.owner_user_id"
                +" where x.updated>=? and x.updated<? and u.role='OWNER' and u.account_status='ACTIVE'"
                +" and u.email_verified"
                +" and not exists(select 1 from settlement_digest d where d.recipient=s.owner_user_id"
                +" and d.shop=v.shop and d.report_day=?)"
                +" group by s.owner_user_id,v.shop order by v.shop limit 50"
                +" on conflict(recipient,shop,report_day) do nothing",
            Date.valueOf(day),java.sql.Timestamp.from(from.toInstant()),
            java.sql.Timestamp.from(to.toInstant()),Date.valueOf(day));
    }

    boolean deliverOne() {
        UUID lease=UUID.randomUUID();
        var rows=db.queryForList(
            "update settlement_digest set delivery='SENDING',claim=?,attempts=attempts+1,"
                +" retry_at=now()+interval '3 minutes'"
                +" where id=(select id from settlement_digest where delivery='PENDING'"
                +" and retry_at<=now() and attempts<3 order by retry_at,id limit 1 for update skip locked)"
                +" returning id,recipient,shop,report_day,completed_count,completed_paise,"
                +" processing_count,processing_paise,failed_count,reversed_count,attempts",
            lease);
        if (rows.isEmpty()) return false;
        Map<String,Object> row=rows.getFirst();
        var eligible=db.queryForList(
            "select u.email,s.name salon from settlement_digest d join shops s on s.id=d.shop"
                +" join users u on u.id=d.recipient"
                +" where d.id=? and s.owner_user_id=u.id and u.role='OWNER'"
                +" and u.account_status='ACTIVE' and u.email_verified",
            row.get("id"));
        String outcome="SKIPPED",provider=null,reason=null;
        if (!eligible.isEmpty()) {
            try {
                var data=eligible.getFirst();
                var result=email.send(GullyGroomEmailTemplates.message((String)data.get("email"),
                    "GullyGroom daily settlement summary", "Your daily settlement summary",
                    (String)data.get("salon")+" · "+row.get("report_day"),
                    "This is a snapshot of settlement records last updated during the reporting day. Processing amounts are separate from completed settlements.",
                    "Settlement summary", List.of(
                        new Detail("Completed settlements",row.get("completed_count").toString()),
                        new Detail("Completed amount",money(row.get("completed_paise"))),
                        new Detail("Processing settlements",row.get("processing_count").toString()),
                        new Detail("Processing amount",money(row.get("processing_paise"))),
                        new Detail("Failed settlements",row.get("failed_count").toString()),
                        new Detail("Reversed settlements",row.get("reversed_count").toString())),
                    "Open owner dashboard",site.replaceAll("/+$","")+"/owner/dashboard"));
                outcome=result.accepted()?"ACCEPTED":"FAILED";
                provider=result.providerMessageId();
            } catch (RuntimeException ignored) {
                outcome="REVIEW";
                reason="UNKNOWN_PROVIDER_OUTCOME";
            }
        }
        if ("FAILED".equals(outcome) && ((Number)row.get("attempts")).intValue()<3) outcome="PENDING";
        int updated = db.update(
            "update settlement_digest set delivery=?,provider_id=?,claim=null,delivery_reason=?,"
                +" accepted_at=case when ?='ACCEPTED' then now() end,"
                +" retry_at=now()+interval '1 minute'*attempts*attempts where id=? and claim=?",
            outcome,provider,reason,outcome,row.get("id"),lease);
        if (metrics != null && updated == 1) metrics.delivery("settlement_digest", switch (outcome) {
            case "ACCEPTED" -> "accepted";
            case "PENDING" -> "retry";
            case "REVIEW" -> "review";
            case "SKIPPED" -> "skipped";
            default -> "failed";
        }, 1);
        return true;
    }

    private static String money(Object value) {
        return "INR "+BigDecimal.valueOf(((Number)value).longValue(),2).toPlainString();
    }
}
