package com.gullygroom.operations;

import com.gullygroom.common.exception.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/reviews")
@Transactional
class ReviewDiscussion {
    enum Reason { SPAM, ABUSE, IMAGE, FAKE, PRIVACY, HARASSMENT, OTHER, VERIFIED, INSUFFICIENT_EVIDENCE }
    enum Action { HIDE, REMOVE, RESTORE, DISMISS, START_APPEAL, ACCEPT_APPEAL, REJECT_APPEAL, CLOSE_APPEAL }
    record Decision(Action action, Reason reason, long revision) {}
    record Message(String text,long revision) {}

    private final SalonAccess a;
    @Value("${reviews.reply-limit:500}") int replyLimit;
    @Value("${reviews.appeal-limit:500}") int appealLimit;

    ReviewDiscussion(SalonAccess a) { this.a=a; }

    private long admin() {
        long user=a.actor();
        if (!a.exists("select from users where id=? and role='ADMIN' and account_status='ACTIVE' for share",user))
            throw new AccessDeniedException("Administrator required.");
        return user;
    }

    private Map<String,Object> lock(UUID id) {
        a.lockReceipt(id);
        return a.one("""
            select r.shop,r.recipient,r.restricted,v.visibility,v.revision from visit_reviews v
            join review_receipts r on v.visit=r.visit where v.id=? and v.visibility<>'DELETED' for update of v
            """,id);
    }

    private static void require(boolean valid) {
        if(!valid) throw new ConflictException("Review changed or unavailable. Refresh and retry.");
    }

    private String content(String text,int limit) {
        if(text==null || text.isBlank() || text.codePointCount(0,text.length())>Math.min(500,limit)
            || text.codePoints().anyMatch(c->Character.getType(c)==Character.SURROGATE ||
                (Character.isISOControl(c) && c!='\n' && c!='\r')))
            throw new BusinessRuleException("Enter a valid plain text message.");
        return text.strip();
    }

    private Object record(UUID id,Map<String,Object> row,long revision,String action,String reason,String state) {
        SalonAccess.changed(a.db.update("update visit_reviews set revision=revision+1,visibility=? where id=? and revision=?",
            state,id,revision));
        a.db.update("insert into review_history(review,revision,actor,action,prior,visibility,reason) values(?,?,?,?,?,?,?)",
            id,revision+1,a.actor(),action,row.get("visibility"),state,reason);
        return Map.of("revision",revision+1);
    }

    // Reports serialize the hourly limit on the user. Take that row before
    // the receipt for replies too, including the FK write to review_history.
    private long lockActor() {
        long actor=a.actor();
        a.one("select id from users where id=? and account_status='ACTIVE' for update",actor);
        return actor;
    }

    @PutMapping("/{id}/reply")
    public Object reply(@PathVariable UUID id,@RequestBody Message body) {
        lockActor();
        var row=lock(id);
        long owner=a.owner((long)row.get("shop"));
        require("PUBLISHED".equals(row.get("visibility")) && !(boolean)row.get("restricted"));
        SalonAccess.changed(a.db.update("""
            insert into review_replies(review,actor,body) values(?,?,?)
            on conflict(review) do update set body=excluded.body,edited=clock_timestamp()
            where review_replies.actor=excluded.actor
            """,id,owner,content(body.text(),replyLimit)));
        return record(id,row,body.revision(),"REPLY","OWNER","PUBLISHED");
    }

    @DeleteMapping("/{id}/reply")
    public Object removeReply(@PathVariable UUID id,@RequestParam long revision) {
        lockActor();
        var row=lock(id);
        long owner=a.owner((long)row.get("shop"));
        SalonAccess.changed(a.db.update("delete from review_replies where review=? and actor=?",id,owner));
        return record(id,row,revision,"DELETE_REPLY","OWNER",(String)row.get("visibility"));
    }

    @PostMapping("/{id}/reports/{category}")
    public Object report(@PathVariable UUID id,@PathVariable Reason category) {
        long actor=lockActor();
        var row=lock(id);
        require(category!=Reason.VERIFIED && category!=Reason.INSUFFICIENT_EVIDENCE
            && "PUBLISHED".equals(row.get("visibility")) && !(boolean)row.get("restricted")
            && !row.get("recipient").equals(actor));
        if(a.exists("select from review_reports where reporter=? and created>now()-interval '1 hour' offset 9 limit 1",actor))
            throw new RateLimitExceededException(3600,"Report limit reached.");
        SalonAccess.changed(a.db.update("insert into review_reports(review,reporter,category) values(?,?,?) on conflict do nothing",
            id,actor,category.name()));
        return Map.of("status","SUBMITTED");
    }

    @PostMapping("/{id}/appeal")
    public Object appeal(@PathVariable UUID id,@RequestBody Message body) {
        var row=lock(id);
        require(row.get("recipient").equals(a.customer()) && Set.of("HIDDEN","REMOVED").contains(row.get("visibility"))
            && a.exists("select from review_history where review=? and action in ('HIDE','REMOVE')",id));
        SalonAccess.changed(a.db.update("insert into review_appeals(review,body) values(?,?) on conflict do nothing",
            id,content(body.text(),appealLimit)));
        return record(id,row,body.revision(),"APPEAL","SUBMITTED",(String)row.get("visibility"));
    }

    @GetMapping("/owner/{shop}")
    public Object owner(@PathVariable long shop,@RequestParam(defaultValue="0") int page) {
        a.owner(shop);
        if(page<0 || page>10000) throw new BusinessRuleException("Invalid page.");
        return a.db.queryForList("""
            select v.id,v.revision,v.body,v.edited,v.subject,v.rating,b.body reply,b.created,b.edited reply_edited
            from review_receipts r join visit_reviews v on v.visit=r.visit
            left join review_replies b on b.review=v.id where r.shop=? and not r.restricted and v.visibility='PUBLISHED'
            order by v.published desc,v.id limit 20 offset ?
            """,shop,page*20);
    }

    record FraudDecision(UUID caseReference, boolean independentlyConfirmed) {}

    @PostMapping("/eligibility/{visit}/restrict")
    public Object restrict(@PathVariable UUID visit, @RequestBody FraudDecision decision) {
        long actor=admin();
        if (!decision.independentlyConfirmed() || decision.caseReference()==null
                || decision.caseReference().equals(new UUID(0,0)))
            throw new BusinessRuleException("Confirm an independent fraud finding and provide its case reference.");
        // Serialize with publication and reminder dispatch. No refund or report triggers this decision.
        SalonAccess.changed(a.db.update("""
            update review_receipts set restricted=true where visit=? and not restricted
            """,visit));
        UUID incident=a.db.queryForObject("""
            insert into review_fraud_restrictions(visit,actor,case_reference) values(?,?,?) returning decision
            """,UUID.class,visit,actor,decision.caseReference());
        a.db.update("update retention_jobs set status='SUPPRESSED',suppressed_by=? where visit=? and status='WAITING'",
            incident,visit);
        a.db.update("""
            update booking_inbox set obsolete=true where visit=? and event in ('REVIEW','REBOOK')
            and read_at is null
            """,visit);
        return Map.of("restricted",true,"decision",incident);
    }

    enum Correction { WRONG_VISIT, CASE_OVERTURNED, EVIDENCE_CORRECTED }
    record Reversal(UUID decision, Correction reason) {}

    @GetMapping("/eligibility/{visit}/restriction")
    public Object activeRestriction(@PathVariable UUID visit) {
        admin();
        return a.one("""
            select decision,case_reference,decided_at from review_fraud_restrictions
            where visit=? and reversed_at is null
            """,visit);
    }

    @PostMapping("/eligibility/{visit}/reverse")
    public Object reverse(@PathVariable UUID visit,@RequestBody Reversal body) {
        long actor=admin();
        if(body.decision()==null || body.reason()==null)
            throw new BusinessRuleException("Select the active decision and correction reason.");
        // Same lock order as restrict. A stale decision must never lift a later restriction.
        a.one("select visit from review_receipts where visit=? for update",visit);
        SalonAccess.changed(a.db.update("""
            update review_fraud_restrictions set reversed_by=?,reversed_at=clock_timestamp(),reversal_reason=?
            where visit=? and decision=? and reversed_at is null
            """,actor,body.reason().name(),visit,body.decision()));
        SalonAccess.changed(a.db.update("update review_receipts set restricted=false where visit=? and restricted",visit));
        // Dispatch still checks deadlines, newer visits, moderation-independent consumption and cooldown.
        a.db.update("""
            update retention_jobs j set status='WAITING',suppressed_by=null
            from review_receipts r join booking_preferences p on p.recipient=r.recipient
            where r.visit=j.visit and j.visit=? and j.suppressed_by=? and j.status='SUPPRESSED'
              and ((j.kind='REVIEW' and p.review_opt_in and r.completed+interval '720 hours'>clock_timestamp()
                  and not exists(select from visit_reviews v where v.visit=r.visit))
                or (j.kind='REBOOK' and p.rebook_opt_in))
            """,visit,body.decision());
        return Map.of("restricted",false);
    }

    @GetMapping("/queue")
    public Object queue(@RequestParam(defaultValue="0") int page) {
        admin();
        if(page<0 || page>10000) throw new BusinessRuleException("Invalid page.");
        return a.db.queryForList("""
            select v.id,v.visit,r.restricted,v.revision,v.body,v.visibility,v.subject,v.rating,e.body appeal,e.status,
            (select string_agg(m.id::text,',' order by m.position,m.id) from media_assets m
                where m.target=v.media_target and m.kind='REVIEW' and m.state='READY') photos,
            (select string_agg(distinct category,', ') from review_reports where review=v.id and resolved is null) reports
            from visit_reviews v join review_receipts r on r.visit=v.visit left join review_appeals e on e.review=v.id
            where v.visibility in ('HIDDEN','REMOVED') or e.status in ('SUBMITTED','UNDER_REVIEW')
            or exists(select from review_reports where review=v.id and resolved is null)
            order by v.published,v.id limit 20 offset ?
            """,page*20);
    }

    @PostMapping("/{id}/decision")
    public Object decide(@PathVariable UUID id,@RequestBody Decision input) {
        long moderator=admin();
        var row=lock(id);
        String prior=(String)row.get("visibility"), next=prior;
        require(input.action()!=null && input.reason()!=null);
        String reason=input.reason().name();
        switch(input.action()) {
            case HIDE, REMOVE, DISMISS -> {
                require(prior.equals("PUBLISHED"));
                if(input.action()!=Action.DISMISS) next=input.action()==Action.HIDE?"HIDDEN":"REMOVED";
                int resolved=a.db.update("""
                    update review_reports set resolved=clock_timestamp(),moderator=?,reason=?
                    where review=? and resolved is null
                    """,moderator,reason,id);
                if(input.action()==Action.DISMISS) require(resolved>0);
            }
            case RESTORE -> {
                require(!prior.equals("PUBLISHED") && !(boolean)row.get("restricted") && a.exists("""
                    select from visit_reviews v join review_receipts r on r.visit=v.visit
                    join gg_visits g on g.id=r.visit join users u on u.id=r.recipient
                    where v.id=? and v.rating is not null and r.received is not null
                    and g.state='DONE' and u.account_status='ACTIVE' and u.email_verified
                    and not exists(select from review_appeals where review=v.id and status in ('SUBMITTED','UNDER_REVIEW'))
                    """,id));
                next="PUBLISHED";
            }
            default -> {
                String status=switch(input.action()) {
                    case START_APPEAL -> "UNDER_REVIEW";
                    case ACCEPT_APPEAL -> "ACCEPTED";
                    case REJECT_APPEAL -> "REJECTED";
                    default -> "CLOSED";
                };
                SalonAccess.changed(a.db.update("""
                    update review_appeals set status=?,moderator=?,reason=?,
                    resolved=case when ?='UNDER_REVIEW' then null else clock_timestamp() end
                    where review=? and (status='SUBMITTED' or (status='UNDER_REVIEW' and ?<>'UNDER_REVIEW'))
                    """,status,moderator,reason,status,id,status));
            }
        }
        return record(id,row,input.revision(),input.action().name(),reason,next);
    }
}
