package com.gullygroom.operations;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/shops/{slug}/reviews")
class PublicReviews {
    private final JdbcTemplate db;

    PublicReviews(JdbcTemplate db) {
        this.db = db;
    }

    static String display(String name) {
        if (name == null || !name.matches("[\\p{L}\\p{M} .'-]+")) return "Customer";
        var parts = name.strip().split(" +");
        if (!Character.isLetter(parts[0].isEmpty() ? 0 : parts[0].codePointAt(0))) return "Customer";
        if (parts.length==1) return parts[0];
        int last = parts[parts.length-1].codePointAt(0);
        return parts[0] + (Character.isLetter(last) ? " " + Character.toString(last) + "." : "");
    }

    enum Order { NEWEST, HIGHEST, LOWEST }

    Object list(String slug,int page) { return list(slug,page,Order.NEWEST); }

    @GetMapping
    @org.springframework.transaction.annotation.Transactional(readOnly=true,
        isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public Object list(@PathVariable String slug, @RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="NEWEST") Order order) {
        if (page<0 || page>10000) throw new com.gullygroom.common.exception.BusinessRuleException("Invalid page.");
        String source = """
            from shops s join review_receipts r on r.shop=s.id
            join visit_reviews v on v.visit=r.visit left join user_profiles p on p.user_id=r.recipient
            where s.slug=? and s.status='ACTIVE' and v.subject='SALON'
            and not r.restricted and v.visibility='PUBLISHED'
            """;
        var summary = db.queryForMap("select count(*) count,round(avg(v.rating),2) average " + source,slug);
        var distribution = db.queryForList("select v.rating,count(*) votes "+source+" group by v.rating order by v.rating desc",slug);
        String prefix=switch(order) {
            case HIGHEST -> "v.rating desc,";
            case LOWEST -> "v.rating,";
            default -> "";
        };
        var rows = db.queryForList("""
            select (select string_agg(m.id::text,',' order by m.position,m.id) from media_assets m
            where m.shop=r.shop and m.kind='REVIEW' and m.target=v.media_target and m.state='READY') photos,
            (select body from review_replies where review=v.id) reply,
            v.id,v.rating,v.body,v.published,v.edited is not null edited,p.full_name
            """ + source + " order by "+prefix+" v.published desc,v.id limit 21 offset ?",slug,page*20);
        rows.forEach(row -> row.put("reviewer",display((String)row.remove("full_name"))));
        return Map.of("distribution",distribution,"summary",summary,"more",rows.size()>20,"rows",rows.subList(0,Math.min(rows.size(),20)));
    }
}
