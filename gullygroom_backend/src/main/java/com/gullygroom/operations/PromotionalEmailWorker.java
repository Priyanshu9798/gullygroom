package com.gullygroom.operations;

import com.gullygroom.notification.*;
import com.gullygroom.security.TokenCryptoService;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Leased promotional delivery with a final current-consent and offer check. */
@Component
class PromotionalEmailWorker {
    private final JdbcTemplate db;
    private final EmailSender sender;
    private final TokenCryptoService tokens;

    @Value("${PROMOTIONAL_EMAIL_ENABLED:false}") boolean enabled;
    @Value("${BOOKING_SITE_URL:https://gullygroom.anonymouschat.online}") String site;

    PromotionalEmailWorker(JdbcTemplate db, EmailSender sender, TokenCryptoService tokens) {
        this.db=db; this.sender=sender; this.tokens=tokens;
    }

    @Scheduled(fixedDelayString = "${PROMOTIONAL_EMAIL_POLL_MS:60000}")
    public void sendBatch() {
        if (!enabled) return;
        db.update("update promotional_inbox set delivery='FAILED' where delivery='SENDING' and retry_at<=now() and attempts>=3");
        for (int i=0;i<20 && deliverOne();i++) { /* bounded provider calls */ }
    }

    boolean deliverOne() {
        UUID lease=UUID.randomUUID();
        var claims=db.queryForList("""
            update promotional_inbox set delivery='SENDING',claim=?,attempts=attempts+1,
              retry_at=now()+interval '3 minutes'
            where id=(select id from promotional_inbox where delivery in ('PENDING','SENDING')
              and retry_at<=now() and attempts<3 order by retry_at,id limit 1 for update skip locked)
            returning id,campaign,recipient,attempts
            """,lease);
        if (claims.isEmpty()) return false;
        var claim=claims.getFirst();
        long id=((Number)claim.get("id")).longValue();
        var eligible=db.queryForList("""
            select c.kind,c.published_at,u.email,
              case when c.kind='SALON' then so.name else po.name end title,
              case when c.kind='SALON' then s.name else 'GullyGroom' end source,
              case when c.kind='SALON' then so.code else po.code end code,
              case when c.kind='SALON' then so.ends_at else po.ends_at end ends_at,
              s.slug,coalesce(a.timezone,'Asia/Kolkata') salon_timezone,
              so.kind salon_kind,so.discount_bps,so.discount_paise,
              so.minimum_service_paise,so.weekday,so.local_start_minute,so.local_end_minute,
              (select string_agg(x.name,', ' order by x.name) from shop_services x
                  where x.shop_id=so.shop and x.id=any(so.required_services)) services
            from promotional_inbox n join promotional_campaigns c on c.id=n.campaign
            join users u on u.id=n.recipient join marketing_preferences p on p.recipient=u.id
            left join salon_offers so on c.kind='SALON' and so.id=c.offer_id
            left join shops s on s.id=so.shop
            left join shop_addresses a on a.shop_id=so.shop
            left join offer_campaigns po on c.kind='PLATFORM' and po.id=c.offer_id
            where n.id=? and u.role='CUSTOMER' and u.account_status='ACTIVE' and u.email_verified
              and p.promotional_email and p.email_enabled_at<=c.published_at
              and ((c.kind='SALON' and p.favourite_offers and p.favourite_enabled_at<=c.published_at
                    and so.status='ACTIVE' and so.approved_by is not null and s.status='ACTIVE'
                    and so.starts_at<=now() and so.ends_at>now()
                    and so.reserved_paise+so.spent_paise<so.budget_paise
                    and (select count(*) from salon_offer_redemptions r where r.offer=so.id
                      and r.status in ('RESERVED','CONSUMED'))<so.max_redemptions
                    and not exists(select 1 from salon_offer_redemptions r where r.offer=so.id
                      and r.customer=u.id and r.status in ('RESERVED','CONSUMED'))
                    and exists(select 1 from customer_favourites f where f.customer=u.id
                        and f.shop=so.shop and f.staff is null and f.created<=c.published_at)
                    and (so.kind<>'FIRST_VISIT' or not exists(select 1 from gg_visits v
                        where v.customer=u.id and v.shop=so.shop and v.state='DONE')))
                or (c.kind='PLATFORM' and p.platform_offers and p.platform_enabled_at<=c.published_at
                    and po.status='ACTIVE' and po.benefit='CUSTOMER_FEE_WAIVER'
                    and po.starts_at<=now() and po.ends_at>now()
                    and po.reserved_paise+po.spent_paise<po.budget_paise
                    and (select count(*) from offer_redemptions r where r.campaign=po.id
                      and r.status in ('RESERVED','CONSUMED'))<po.max_redemptions
                    and not exists(select 1 from offer_redemptions r where r.campaign=po.id
                      and r.customer=u.id and r.status in ('RESERVED','CONSUMED'))))
            """,id);
        String outcome="SKIPPED",provider=null;
        if (!eligible.isEmpty()) {
            String raw=tokens.generateOpaqueToken();
            db.update("""
                insert into promotional_unsubscribe_tokens(token_hash,recipient,expires_at)
                values(?,?,now()+interval '1 year')
                """,tokens.sha256Hex(raw),claim.get("recipient"));
            try {
                var result=sender.send(render(id,raw,eligible.getFirst()));
                outcome=result.accepted()?"ACCEPTED":"FAILED";
                provider=result.providerMessageId();
            } catch (RuntimeException failed) { outcome="FAILED"; }
        }
        if ("FAILED".equals(outcome) && ((Number)claim.get("attempts")).intValue()<3)
            outcome="PENDING";
        db.update("""
            update promotional_inbox set delivery=?,provider_id=?,claim=null,
              accepted_at=case when ?='ACCEPTED' then now() end,
              retry_at=now()+interval '1 minute'*attempts*attempts where id=? and claim=?
            """,outcome,provider,outcome,id,lease);
        return true;
    }

    EmailMessage render(long id,String raw,Map<String,Object> offer) {
        String base=site.replaceAll("/+$", "");
        var details=new ArrayList<GullyGroomEmailTemplates.Detail>();
        details.add(new GullyGroomEmailTemplates.Detail("Offer",(String)offer.get("title")));
        if ("SALON".equals(offer.get("kind"))) {
            details.add(new GullyGroomEmailTemplates.Detail("Salon",(String)offer.get("source")));
            Number bps=(Number)offer.get("discount_bps"),paise=(Number)offer.get("discount_paise");
            if (bps.intValue()>0) details.add(new GullyGroomEmailTemplates.Detail("Discount",bps.intValue()/100.0+"%"));
            else details.add(new GullyGroomEmailTemplates.Detail("Discount","INR "+BigDecimal.valueOf(paise.longValue(),2)));
            if (offer.get("services")!=null) details.add(new GullyGroomEmailTemplates.Detail("Eligible services",(String)offer.get("services")));
            if (((Number)offer.get("minimum_service_paise")).longValue()>0)
                details.add(new GullyGroomEmailTemplates.Detail("Minimum service value",
                    "INR "+BigDecimal.valueOf(((Number)offer.get("minimum_service_paise")).longValue(),2)));
            String kind=(String)offer.get("salon_kind");
            if ("FIRST_VISIT".equals(kind)) details.add(new GullyGroomEmailTemplates.Detail(
                "Condition","First completed visit at this salon only"));
            if ("COMBO".equals(kind)) details.add(new GullyGroomEmailTemplates.Detail(
                "Condition","Required services must be selected together"));
            if ("DAY_SPECIFIC".equals(kind)) details.add(new GullyGroomEmailTemplates.Detail(
                "Day",java.time.DayOfWeek.of(((Number)offer.get("weekday")).intValue()).toString()));
            if ("OFF_PEAK".equals(kind)) details.add(new GullyGroomEmailTemplates.Detail(
                "Local appointment window",minute(((Number)offer.get("local_start_minute")).intValue())+
                    " - "+minute(((Number)offer.get("local_end_minute")).intValue())+
                    " "+offer.get("salon_timezone")));
        } else details.add(new GullyGroomEmailTemplates.Detail("Benefit","Customer fee waiver, subject to booking quote"));
        details.add(new GullyGroomEmailTemplates.Detail("Code",(String)offer.get("code")));
        details.add(new GullyGroomEmailTemplates.Detail("Valid until",
            DateTimeFormatter.ofPattern("dd MMM uuuu, hh:mm a z")
                .withZone(ZoneId.of("Asia/Kolkata"))
                .format(((Timestamp)offer.get("ends_at")).toInstant())));
        return GullyGroomEmailTemplates.promotional((String)offer.get("email"),
            "SALON".equals(offer.get("kind"))?"An offer from a favourite salon":"A GullyGroom offer",
            "A fresh look. A special offer.",
            "SALON".equals(offer.get("kind"))?"Your saved salon has an offer.":"An offer from GullyGroom.",
            "Review the offer and its conditions before booking. Final eligibility and savings are confirmed by the booking quote.",
            details,"Explore this offer",base+"/promotions/"+id,
            base+"/account/profile",base+"/unsubscribe?token="+raw);
    }

    private static String minute(int value) {
        return "%02d:%02d".formatted(value/60,value%60);
    }
}
