package com.gullygroom.operations;

import com.gullygroom.common.exception.BusinessRuleException;
import java.sql.Timestamp;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.annotation.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/reputation")
@Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
class Reputation {
    private final SalonAccess a;
    private final int cohort;
    Reputation(SalonAccess a,@Value("${reviews.minimum-cohort:5}") int cohort) {
        this.a=a;
        this.cohort=Math.max(5,cohort);
    }

    @GetMapping
    public Object report(@RequestParam(required=false) Long shop,
                         @RequestParam(defaultValue="30") int days,
                         @RequestParam(required=false) LocalDate start,
                         @RequestParam(required=false) LocalDate end) {
        boolean owner=shop!=null;
        long actor=a.actor();
        if(owner) a.owner(shop);
        else if(!a.exists("""
            select from users u where u.id=? and u.account_status='ACTIVE' and u.role in ('STAFF','OWNER')
            and exists(select from shop_staff t where t.user_id=u.id)
            """,actor)) throw new AccessDeniedException("Barber account required.");
        String zone=owner?(String)a.one("""
            select coalesce((select timezone from shop_addresses where shop_id=?),'Asia/Kolkata') zone
            """,shop).get("zone"):"Asia/Kolkata";
        ZoneId tz=ZoneId.of(zone);
        if(start==null && end==null && Set.of(7,30,90).contains(days)) {
            end=LocalDate.now(tz);
            start=end.minusDays(days-1);
        }
        if(start==null || end==null || end.isBefore(start) || ChronoUnit.DAYS.between(start,end)>=365
            || start.getYear()<2000 || end.getYear()>9999) throw new BusinessRuleException("Select 1 to 365 days.");
        var from=Timestamp.from(start.atStartOfDay(tz).toInstant());
        var until=Timestamp.from(end.plusDays(1).atStartOfDay(tz).toInstant());
        long id=owner?shop:actor;
        String source=" from eligible_ratings v left join review_replies b on b.review=v.id where "+
            (owner?"v.subject='SALON' and v.shop=?":"v.subject='BARBER' and v.performer=?");
        String window=source+" and v.published>=? and v.published<?";
        var result=new LinkedHashMap<String,Object>();
        result.put("zone",zone);
        result.put("start",start);
        result.put("end",end);
        String average="select count(*) votes,round(avg(v.rating),2) average";
        result.put("lifetime",a.one(average+source,id));
        result.put("period",a.one(average+(owner?",count(*) filter(where b.review is null) awaiting":"" )+window,id,from,until));
        result.put("distribution",a.db.queryForList("select v.rating,count(*) votes"+window+" group by v.rating order by v.rating desc",id,from,until));
        result.put("trend",a.db.queryForList(average+",(v.published at time zone ?)::date as day"+window+" group by 3 order by 3",zone,id,from,until));
        if(owner) {
            result.put("barbers",a.db.queryForList("""
                select t.display_name barber,count(*) votes,round(avg(v.rating),2) average
                from eligible_ratings v join gg_visits g on g.id=v.visit
                join shop_staff t on t.shop_id=g.shop and t.id=g.staff
                where v.shop=? and v.subject='BARBER' and v.published>=? and v.published<?
                group by v.performer,t.display_name order by votes desc,v.performer limit 100
                """,shop,from,until));
            result.put("retention",a.db.queryForList("""
                with visits as (
                    select r.recipient,(r.completed at time zone ?)::date as day,
                      exists(select from review_receipts prev where prev.shop=r.shop and prev.recipient=r.recipient
                        and prev.completed<r.completed and not prev.restricted and prev.performed is not null
                        and prev.received is not null) again
                    from review_receipts r where r.shop=? and r.completed>=? and r.completed<?
                      and not r.restricted and r.received is not null and r.performed is not null
                )
                select day,count(distinct recipient) customers,
                  count(distinct recipient) filter(where again) returning_customers,
                  count(*) filter(where again) repeat_visits
                from visits group by grouping sets((),(day))
                having count(distinct recipient)>=? order by day nulls first
                """,zone,shop,from,until,cohort));
        } else {
            result.put("recent",a.db.queryForList("""
                select v.rating,v.body,v.published from eligible_ratings e join visit_reviews v on v.id=e.id
                where e.performer=? and e.subject='BARBER' and e.published>=? and e.published<?
                order by e.published desc,e.id limit 20
                """,actor,from,until));
        }
        return result;
    }
}
