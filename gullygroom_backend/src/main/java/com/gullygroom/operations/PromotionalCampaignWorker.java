package com.gullygroom.operations;

import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Bounded, restartable fan-out of offers already published by the authoritative tables. */
@Component
class PromotionalCampaignWorker {
    private static final int BATCH = 100;
    private final JdbcTemplate db;

    PromotionalCampaignWorker(JdbcTemplate db) { this.db = db; }

    @Scheduled(fixedDelayString = "${PROMOTIONAL_FANOUT_POLL_MS:60000}")
    @Transactional
    public void processOneBatch() {
        db.update("""
            update promotional_campaigns c set status='CANCELLED' where c.status='PENDING' and (
              (c.kind='SALON' and not exists(select 1 from salon_offers o join shops s on s.id=o.shop
                  where o.id=c.offer_id and o.approved_by is not null and o.status='ACTIVE'
                  and s.status='ACTIVE' and o.ends_at>now()
                  and o.reserved_paise+o.spent_paise<o.budget_paise))
              or (c.kind='PLATFORM' and not exists(select 1 from offer_campaigns o
                  where o.id=c.offer_id and o.status='ACTIVE' and o.benefit='CUSTOMER_FEE_WAIVER'
                  and o.ends_at>now() and o.reserved_paise+o.spent_paise<o.budget_paise))
            )
            """);
        List<Map<String, Object>> claims = db.queryForList("""
            select c.id,c.kind,c.offer_id,c.published_at,c.audience_max_id,c.cursor_id
            from promotional_campaigns c
            where c.status='PENDING' and (
              (c.kind='SALON' and exists(select 1 from salon_offers o join shops s on s.id=o.shop
                  where o.id=c.offer_id and o.approved_by is not null and o.status='ACTIVE'
                  and s.status='ACTIVE' and o.starts_at<=now() and o.ends_at>now()
                  and o.reserved_paise+o.spent_paise<o.budget_paise))
              or (c.kind='PLATFORM' and exists(select 1 from offer_campaigns o
                  where o.id=c.offer_id and o.status='ACTIVE' and o.benefit='CUSTOMER_FEE_WAIVER'
                  and o.starts_at<=now() and o.ends_at>now()
                  and o.reserved_paise+o.spent_paise<o.budget_paise))
            ) order by c.id limit 1 for update of c skip locked
            """);
        if (claims.isEmpty()) return;
        var c = claims.getFirst();
        long campaign = ((Number)c.get("id")).longValue();
        long after = ((Number)c.get("cursor_id")).longValue();
        long ceiling = ((Number)c.get("audience_max_id")).longValue();
        Long last = db.query("select max(id) from (select id from users where id>? and id<=? order by id limit ?) slice",
            rs -> rs.next() ? (Long)rs.getObject(1) : null, after, ceiling, BATCH);
        if (last == null) {
            db.update("update promotional_campaigns set status='DONE' where id=?", campaign);
            return;
        }
        if ("SALON".equals(c.get("kind"))) {
            db.update("""
                insert into promotional_inbox(campaign,recipient)
                select ?,u.id from users u join marketing_preferences p on p.recipient=u.id
                join salon_offers o on o.id=? join shops s on s.id=o.shop
                where u.id>? and u.id<=? and u.role='CUSTOMER' and u.account_status='ACTIVE'
                and u.email_verified and p.favourite_offers and p.favourite_enabled_at<=?
                and o.status='ACTIVE' and o.approved_by is not null and s.status='ACTIVE'
                and o.starts_at<=now() and o.ends_at>now()
                and o.reserved_paise+o.spent_paise<o.budget_paise
                and exists(select 1 from customer_favourites f where f.customer=u.id
                    and f.shop=o.shop and f.staff is null and f.created<=?)
                and (o.kind<>'FIRST_VISIT' or not exists(select 1 from gg_visits v
                    where v.customer=u.id and v.shop=o.shop and v.state='DONE'))
                on conflict do nothing
                """,campaign,c.get("offer_id"),after,last,c.get("published_at"),c.get("published_at"));
        } else {
            db.update("""
                insert into promotional_inbox(campaign,recipient)
                select ?,u.id from users u join marketing_preferences p on p.recipient=u.id
                join offer_campaigns o on o.id=?
                where u.id>? and u.id<=? and u.role='CUSTOMER' and u.account_status='ACTIVE'
                and u.email_verified and p.platform_offers and p.platform_enabled_at<=?
                and o.status='ACTIVE' and o.benefit='CUSTOMER_FEE_WAIVER'
                and o.starts_at<=now() and o.ends_at>now()
                and o.reserved_paise+o.spent_paise<o.budget_paise
                on conflict do nothing
                """,campaign,c.get("offer_id"),after,last,c.get("published_at"));
        }
        db.update("update promotional_campaigns set cursor_id=? where id=?",last,campaign);
        if (last >= ceiling || db.queryForObject(
            "select not exists(select 1 from users where id>? and id<=?)",Boolean.class,last,ceiling))
            db.update("update promotional_campaigns set status='DONE' where id=?",campaign);
    }
}
