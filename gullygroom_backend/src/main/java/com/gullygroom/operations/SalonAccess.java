package com.gullygroom.operations;

import com.gullygroom.common.exception.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

@Component
class SalonAccess {

    final JdbcTemplate db;

    SalonAccess(JdbcTemplate db) {
        this.db = db;
    }

    // Always acquire the parent first, in a separate statement. After a wait, the
    // following authorization query sees the committed restriction and review state.
    void lockReceipt(UUID review) {
        one("select visit from review_receipts where visit=(select visit from visit_reviews where id=?) for update",review);
    }

    long actor() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof Jwt token)) throw new AccessDeniedException(
            "Sign in required."
        );
        return Long.parseLong(token.getSubject());
    }

    long customer() {
        long id = actor();
        if (
            !exists("select 1 from users where id=? and role='CUSTOMER' and account_status='ACTIVE'", id)
        ) throw new AccessDeniedException("Customer account required");
        return id;
    }

    long staff() {
        long id = actor();
        if (!exists("select 1 from users where id=? and role='STAFF' and account_status='ACTIVE'", id))
            throw new AccessDeniedException("Staff account required.");
        return id;
    }

    long ownerActor() {
        long id = actor();
        if (!exists("select 1 from users where id=? and role='OWNER' and account_status='ACTIVE'", id))
            throw new AccessDeniedException("Salon owner access required.");
        return id;
    }

    long barber() {
        long id = actor();
        if (!exists("select 1 from users where id=? and role in ('STAFF','OWNER') and account_status='ACTIVE'", id))
            throw new AccessDeniedException("Barber account required.");
        return id;
    }

    long owner(long shop) {
        long user = actor();
        if (
            !exists(
                "select 1 from shops s join users u on u.id=s.owner_user_id where s.id=? and u.id=? and u.role='OWNER' and u.account_status='ACTIVE'",
                shop,
                user
            )
        ) throw new AccessDeniedException("Salon owner access required.");
        return user;
    }

    void member(long shop, long staff) {
        if (
            !exists(
                """
                   select 1 from shop_staff t join users u on u.id=t.user_id
                   where t.shop_id=? and t.id=? and t.user_id=? and t.status='ACTIVE'
                   and u.role in ('STAFF','OWNER') and u.account_status='ACTIVE'""",
                shop,
                staff,
                actor()
            )
        ) throw new AccessDeniedException("Active membership required.");
    }

    void lock(long shop) {
        owner(shop);
        one(
            "select id from shops where id=? and owner_user_id=? and status not in ('ARCHIVED','SUSPENDED') for update",
            shop,
            actor()
        );
    }

    // Called with the same salon row locked as the reservation writer.
    void protectVisits(long shop, Long staff, Long chair, Long service) {
        if (exists("""
            select 1 from gg_visits v where v.shop=? and v.released>clock_timestamp()
            and (v.state in ('CONFIRMED','CHECKED_IN','IN_PROGRESS')
                 or (v.state in ('PAY','REQUESTED') and v.deadline>clock_timestamp()))
            and v.staff=coalesce(?,v.staff) and v.chair=coalesce(?,v.chair)
            and (cast(? as bigint) is null or v.service=? or exists(
                select from visit_items i where i.visit=v.id and i.service=?))
            limit 1
            """, shop, staff, chair, service, service, service))
            throw new ConflictException("Reschedule or cancel affected appointments before disabling this resource.");
    }

    boolean exists(String sql, Object... args) {
        return !db.queryForList(sql, args).isEmpty();
    }

    Map<String, Object> one(String sql, Object... args) {
        var rows = db.queryForList(sql, args);
        if (rows.isEmpty()) throw new ResourceNotFoundException("Resource unavailable.");
        return rows.getFirst();
    }

    static void changed(int count) {
        if (count != 1) throw new ConflictException("Record changed or unavailable. Refresh and retry.");
    }
}
