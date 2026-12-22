package com.gullygroom.operations;

import com.gullygroom.common.exception.*;
import java.util.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/favourites")
class Favourites {
    private final SalonAccess access;

    Favourites(SalonAccess access) {
        this.access = access;
    }

    private static final String AVAILABLE = """
        s.status='ACTIVE' and (t.id is null or (t.status='ACTIVE' and t.bookable and exists(
          select from staff_services f join shop_services x on x.id=f.service_id
          where f.shop_id=s.id and f.staff_id=t.id and f.active and x.status='ACTIVE')))
        """;

    @GetMapping
    public Object page(@RequestParam(defaultValue="0") long before) {
        var rows = access.db.queryForList("""
            select round(case when f.staff is null then ss.mean else bs.mean end,2) average,coalesce(case when f.staff is null then ss.votes else bs.votes end,0) votes,f.id,f.created,s.slug,s.name,f.staff,t.display_name,(
            """ + AVAILABLE + """
            ) available from customer_favourites f join shops s on s.id=f.shop
            left join shop_staff t on t.shop_id=f.shop and t.id=f.staff
            left join salon_scores ss on ss.shop=f.shop left join barber_scores bs on bs.performer=t.user_id
            where f.customer=? and (?=0 or f.id<?) order by f.id desc limit 31
            """,access.customer(),before,before);
        return Map.of("rows",rows.subList(0,Math.min(rows.size(),30)),"more",rows.size()>30,
            "total",access.db.queryForObject("select count(*) from customer_favourites where customer=?",Long.class,access.customer()));
    }

    // Resolve only visible targets outside the first page. A slug denotes a salon, a numeric ID a staff membership.
    @GetMapping("/membership")
    public Object membership(@RequestParam String slug, @RequestParam(required=false) Long staff) {
        return Map.of("saved",access.exists("""
            select from customer_favourites f join shops s on s.id=f.shop
            where f.customer=? and s.slug=? and f.staff is not distinct from ?
            """,access.customer(),slug,staff));
    }

    private long lock() {
        long actor = access.customer();
        access.one("select id from users where id=? and role='CUSTOMER' and account_status='ACTIVE' for update",actor);
        return actor;
    }

    @Transactional
    @PutMapping("/{slug}")
    public Object save(@PathVariable String slug, @RequestParam(required=false) Long staff) {
        long actor = lock();
        int count = access.db.update("""
            insert into customer_favourites(customer,shop,staff)
            select ?,s.id,t.id from shops s left join shop_staff t on t.shop_id=s.id and t.id=?
            where s.slug=? and (cast(? as bigint) is null or t.id is not null) and
            """ + AVAILABLE + " on conflict do nothing",actor,staff,slug,staff);
        if (count==0 && !access.exists("""
            select from customer_favourites f join shops s on s.id=f.shop
            where f.customer=? and s.slug=? and f.staff is not distinct from ?
            """,actor,slug,staff)) throw new ResourceNotFoundException("Favourite unavailable.");
        return Map.of("saved",true);
    }

    @Transactional
    @DeleteMapping("/{slug}")
    public Object remove(@PathVariable String slug, @RequestParam(required=false) Long staff) {
        access.db.update("""
            delete from customer_favourites f using shops s where f.shop=s.id and f.customer=?
            and s.slug=? and f.staff is not distinct from ?
            """,lock(),slug,staff);
        return Map.of("saved",false);
    }
}
