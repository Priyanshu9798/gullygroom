package com.gullygroom.operations;

import java.util.List;
import java.util.Map;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.*;

/** Customer-scoped offer history. Availability is derived from current offer state. */
@RestController
@RequestMapping("/api/v1/notifications/offers")
class PromotionalNotices {
    private final SalonAccess access;
    PromotionalNotices(SalonAccess access) { this.access = access; }

    @GetMapping
    public Map<String, Object> page(@RequestParam(defaultValue = "0") long before) {
        long customer = access.customer();
        if (before < 0) throw new IllegalArgumentException("Invalid cursor.");
        List<Map<String,Object>> rows = access.db.queryForList("""
            select n.id,n.created_at created,n.read_at,c.kind,
              case when c.kind='SALON' then so.name else po.name end title,
              case when c.kind='SALON' then s.name else 'GullyGroom' end source,
              case when c.kind='SALON' then so.status='ACTIVE' and so.starts_at<=now()
                and so.ends_at>now() and s.status='ACTIVE'
                and so.reserved_paise+so.spent_paise<so.budget_paise
                and (select count(*) from salon_offer_redemptions r where r.offer=so.id
                  and r.status in ('RESERVED','CONSUMED'))<so.max_redemptions
                else po.status='ACTIVE' and po.starts_at<=now() and po.ends_at>now()
                and po.benefit='CUSTOMER_FEE_WAIVER'
                and po.reserved_paise+po.spent_paise<po.budget_paise
                and (select count(*) from offer_redemptions r where r.campaign=po.id
                  and r.status in ('RESERVED','CONSUMED'))<po.max_redemptions end available,
              '/promotions/'||n.id link
            from promotional_inbox n join promotional_campaigns c on c.id=n.campaign
            left join salon_offers so on c.kind='SALON' and so.id=c.offer_id
            left join shops s on s.id=so.shop
            left join offer_campaigns po on c.kind='PLATFORM' and po.id=c.offer_id
            where n.recipient=? and (?=0 or n.id<?) order by n.id desc limit 21
            """,customer,before,before);
        return Map.of("rows",rows.subList(0,Math.min(rows.size(),20)),"more",rows.size()>20);
    }

    @GetMapping("/{id}")
    public Map<String,Object> detail(@PathVariable long id) {
        long customer = access.customer();
        return access.one("""
            select n.id,c.kind,
              case when c.kind='SALON' then so.name else po.name end title,
              case when c.kind='SALON' then s.name else 'GullyGroom' end source,
              case when c.kind='SALON' then so.code else po.code end code,
              case when c.kind='SALON' then so.starts_at else po.starts_at end starts_at,
              case when c.kind='SALON' then so.ends_at else po.ends_at end ends_at,
              case when c.kind='SALON' then so.status='ACTIVE' and so.starts_at<=now()
                and so.ends_at>now() and s.status='ACTIVE'
                and so.reserved_paise+so.spent_paise<so.budget_paise
                and (select count(*) from salon_offer_redemptions r where r.offer=so.id
                  and r.status in ('RESERVED','CONSUMED'))<so.max_redemptions
                else po.status='ACTIVE' and po.starts_at<=now() and po.ends_at>now()
                and po.benefit='CUSTOMER_FEE_WAIVER'
                and po.reserved_paise+po.spent_paise<po.budget_paise
                and (select count(*) from offer_redemptions r where r.campaign=po.id
                  and r.status in ('RESERVED','CONSUMED'))<po.max_redemptions end available,
              s.slug salon_slug,coalesce(a.timezone,'Asia/Kolkata') salon_timezone,
              so.kind salon_kind,so.discount_bps,so.discount_paise,
              so.minimum_service_paise,
              coalesce((select string_agg(x.name,', ' order by x.name) from shop_services x
                where x.shop_id=so.shop and x.id=any(so.required_services)),'') eligible_services,
              so.weekday,so.local_start_minute,
              so.local_end_minute,po.benefit
            from promotional_inbox n join promotional_campaigns c on c.id=n.campaign
            left join salon_offers so on c.kind='SALON' and so.id=c.offer_id
            left join shops s on s.id=so.shop
            left join shop_addresses a on a.shop_id=so.shop
            left join offer_campaigns po on c.kind='PLATFORM' and po.id=c.offer_id
            where n.id=? and n.recipient=?
            """,id,customer);
    }

    @PostMapping("/{id}/read")
    public Map<String,Object> read(@PathVariable long id) {
        if (access.db.update("update promotional_inbox set read_at=coalesce(read_at,now()) where id=? and recipient=?",
            id,access.customer()) != 1) throw new AccessDeniedException("Notification unavailable");
        return Map.of("read",true);
    }
}
