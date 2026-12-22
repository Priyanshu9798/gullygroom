package com.gullygroom.operations;

import com.gullygroom.common.exception.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

@Service
@Transactional
class ReviewService {
    enum Subject { SALON, BARBER }
    enum Confirmation { RECEIVED, PERFORMED }

    private final SalonAccess a;

    ReviewService(SalonAccess a) {
        this.a = a;
    }

    private static final String CANDIDATE = """
        from review_receipts r join gg_visits v on v.id=r.visit
        join users u on u.id=r.recipient join shops s on s.id=r.shop
        where r.visit=? and not r.restricted and v.state='DONE' and v.customer=r.recipient
        and u.role='CUSTOMER' and u.account_status='ACTIVE' and u.email_verified
        and s.owner_user_id<>r.recipient
        and not exists(select from shop_staff t where t.shop_id=r.shop and t.user_id=r.recipient)
        and r.completed<=clock_timestamp() and r.completed+interval '720 hours'>clock_timestamp()
        """;

    public Map<String,Object> status(UUID visit) {
        long user = a.actor();
        var candidates = a.db.queryForList("""
            select recipient=? customer,received is not null received,performed is not null performed,
            (extract(epoch from completed+interval '720 hours')*1000)::bigint submit_until,
            not restricted and completed+interval '720 hours'>clock_timestamp() as open
            from review_receipts where visit=? and ? in (recipient,performer)
            """,user,visit,user);
        if (candidates.isEmpty()) return Map.of("available",false);
        var info = candidates.getFirst();
        info.put("available",true);
        if (Boolean.TRUE.equals(info.get("customer"))) {
            a.customer();
            info.put("reviews",a.db.queryForList("""
                select (select status from review_appeals where review=visit_reviews.id) appeal,
                id,subject,rating,body,visibility,revision,media_target,(select shop from review_receipts r where r.visit=visit_reviews.visit) shop,
                (extract(epoch from published+interval '48 hours')*1000)::bigint edit_until,
                visibility='PUBLISHED' and not (select restricted from review_receipts where visit=visit_reviews.visit)
                and published+interval '48 hours'>clock_timestamp() editable
                from visit_reviews where visit=?
                """,visit));
        }
        return info;
    }

    public void confirm(UUID visit, Confirmation kind) {
        boolean receipt = kind == Confirmation.RECEIVED;
        long actor = receipt ? a.customer() : a.actor();
        String condition = receipt ? " and r.recipient=?" : """
            and r.performer=? and exists(select from users p where p.id=r.performer
            and p.role in ('STAFF','OWNER') and p.account_status='ACTIVE')
            """;
        a.one("select r.visit " + CANDIDATE + condition + " for update of r", visit, actor);
        // Serialize job creation with consent revocation. Workers skip busy receipts.
        a.db.queryForList("""
            select p.recipient from booking_preferences p join review_receipts r on r.recipient=p.recipient
            where r.visit=? for update of p
            """,visit);
        SalonAccess.changed(a.db.update(receipt
            ? "update review_receipts set received=coalesce(received,clock_timestamp()) where visit=?"
            : "update review_receipts set performed=coalesce(performed,clock_timestamp()) where visit=?", visit));
    }

    record Content(int rating, String text) {
        static Content parse(JsonNode data) {
            var score = data.path("rating");
            var text = data.path("text");
            if (!score.isIntegralNumber() || !score.canConvertToInt() || score.asInt()<1 || score.asInt()>5)
                throw new BusinessRuleException("Choose a whole rating from 1 to 5.");
            if (!text.isMissingNode() && !text.isNull() && !text.isString())
                throw new BusinessRuleException("Enter plain text.");
            String value = text.isString() ? text.asString() : "";
            if (value.codePointCount(0,value.length())>500 || value.codePoints().anyMatch(c ->
                Character.getType(c)==Character.SURROGATE || (Character.isISOControl(c) && c!='\n' && c!='\r')))
                throw new BusinessRuleException("Enter up to 500 characters of plain text.");
            return new Content(score.asInt(), value.isBlank() ? null : value.strip());
        }
    }

    public UUID publish(UUID visit, Subject subject, JsonNode input) {
        var content = Content.parse(input);
        a.one("select r.visit " + CANDIDATE + """
            and r.recipient=? and r.received is not null for update of r
            """,visit,a.customer());
        var ids = a.db.queryForList("""
            insert into visit_reviews(visit,subject,rating,body)
            select visit,?,?,? from review_receipts where visit=? and completed+interval '720 hours'>clock_timestamp()
            on conflict(visit,subject) do nothing returning id
            """, UUID.class, subject.name(), content.rating(), content.text(), visit);
        if (ids.isEmpty()) throw new ConflictException("Review opportunity no longer available.");
        return ids.getFirst();
    }

    public void edit(UUID id, long revision, JsonNode input) {
        var content = Content.parse(input);
        a.lockReceipt(id);
        SalonAccess.changed(a.db.update("""
            update visit_reviews v set rating=?,body=?,edited=clock_timestamp(),revision=revision+1
            from review_receipts r where r.visit=v.visit and r.recipient=? and not r.restricted
            and v.id=? and v.revision=? and v.visibility='PUBLISHED'
            and v.published+interval '48 hours'>clock_timestamp()
            """,content.rating(),content.text(),a.customer(),id,revision));
    }

    public void delete(UUID id, long revision) {
        a.lockReceipt(id);
        SalonAccess.changed(a.db.update("""
            update visit_reviews v set rating=null,body=null,edited=null,visibility='DELETED',revision=revision+1
            from review_receipts r where r.visit=v.visit and r.recipient=? and v.id=? and v.revision=?
            and v.visibility<>'DELETED'
            """,a.customer(),id,revision));
    }
}
