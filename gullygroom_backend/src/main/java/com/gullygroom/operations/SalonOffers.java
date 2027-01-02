package com.gullygroom.operations;

import com.gullygroom.common.exception.ConflictException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class SalonOffers {
    record Applied(long offerId,long savingsPaise,PricingEngine.Breakdown pricing) {}
    record NewOffer(String code,String name,String kind,int discountBps,long discountPaise,
        List<Long> requiredServices,Integer weekday,Integer localStartMinute,Integer localEndMinute,
        long minimumServicePaise,long budgetPaise,int maxRedemptions,Instant startsAt,Instant endsAt) {}

    private final JdbcTemplate db;
    SalonOffers(JdbcTemplate db) { this.db=db; }

    @Transactional
    Map<String,Object> create(long shop,long owner,NewOffer offer) {
        if (offer==null || offer.code()==null || !offer.code().matches("[A-Za-z0-9_-]{3,24}") ||
            offer.name()==null || offer.name().isBlank() || offer.name().length()>120 ||
            offer.kind()==null || !Set.of("PERCENT","FIXED","COMBO","FIRST_VISIT","DAY_SPECIFIC","OFF_PEAK").contains(offer.kind()) ||
            ((offer.discountBps()>0)==(offer.discountPaise()>0)) || offer.discountBps()<0 || offer.discountBps()>10000 ||
            offer.discountPaise()<0 || offer.minimumServicePaise()<0 || offer.budgetPaise()<=0 || offer.maxRedemptions()<=0 ||
            offer.startsAt()==null || offer.endsAt()==null || !offer.endsAt().isAfter(offer.startsAt()))
            throw new IllegalArgumentException("Invalid salon offer configuration.");
        var services=offer.requiredServices()==null?List.<Long>of():offer.requiredServices();
        if (services.stream().anyMatch(id->id==null || id<=0) || services.size()!=new HashSet<>(services).size() ||
            (offer.kind().equals("COMBO") && services.size()<2) ||
            (offer.kind().equals("DAY_SPECIFIC") && (offer.weekday()==null || offer.weekday()<1 || offer.weekday()>7)) ||
            (offer.kind().equals("OFF_PEAK") && (offer.localStartMinute()==null || offer.localEndMinute()==null ||
                offer.localStartMinute()<0 || offer.localEndMinute()>1440 || offer.localStartMinute()>=offer.localEndMinute())))
            throw new IllegalArgumentException("Invalid salon offer eligibility.");
        String ids="{"+String.join(",",services.stream().map(String::valueOf).toList())+"}";
        return db.queryForMap("""
            insert into salon_offers(shop,code,name,kind,discount_bps,discount_paise,required_services,weekday,
              local_start_minute,local_end_minute,minimum_service_paise,budget_paise,max_redemptions,starts_at,ends_at,created_by)
            values(?,?,?,?,?,?,?::bigint[],?,?,?,?,?,?,?,?,?) returning id,shop,code,name,kind,status,budget_paise,created_at
            """,shop,offer.code().toUpperCase(Locale.ROOT),offer.name().strip(),offer.kind(),offer.discountBps(),
            offer.discountPaise(),ids,offer.weekday(),offer.localStartMinute(),offer.localEndMinute(),
            offer.minimumServicePaise(),offer.budgetPaise(),offer.maxRedemptions(),
            Timestamp.from(offer.startsAt()),Timestamp.from(offer.endsAt()),owner);
    }

    @Transactional
    Map<String,Object> update(long shop,long id,NewOffer offer) {
        var current=db.queryForMap("select status,reserved_paise,spent_paise,starts_at from salon_offers where id=? and shop=? for update",id,shop);
        if(!"PAUSED".equals(current.get("status")) || ((Number)current.get("reserved_paise")).longValue()!=0 || ((Number)current.get("spent_paise")).longValue()!=0)
            throw new ConflictException("Only a paused offer without redemptions can be edited.");
        if(!((Timestamp)current.get("starts_at")).toInstant().isAfter(Instant.now())) throw new ConflictException("Started offers cannot be edited.");
        if(offer==null || offer.code()==null || !offer.code().matches("[A-Za-z0-9_-]{3,24}") || offer.name()==null || offer.name().isBlank() || offer.name().length()>120 ||
            offer.kind()==null || !Set.of("PERCENT","FIXED","COMBO","FIRST_VISIT","DAY_SPECIFIC","OFF_PEAK").contains(offer.kind()) ||
            ((offer.discountBps()>0)==(offer.discountPaise()>0)) || offer.discountBps()<0 || offer.discountBps()>10000 || offer.discountPaise()<0 ||
            offer.minimumServicePaise()<0 || offer.budgetPaise()<=0 || offer.maxRedemptions()<=0 || offer.startsAt()==null || offer.endsAt()==null || !offer.endsAt().isAfter(offer.startsAt()))
            throw new IllegalArgumentException("Invalid salon offer configuration.");
        var services=offer.requiredServices()==null?List.<Long>of():offer.requiredServices();
        if(services.size()>20 || services.stream().anyMatch(x->x==null||x<=0) || services.size()!=new HashSet<>(services).size() ||
            (offer.kind().equals("COMBO")&&services.size()<2) || (offer.kind().equals("DAY_SPECIFIC")&&(offer.weekday()==null||offer.weekday()<1||offer.weekday()>7)) ||
            (offer.kind().equals("OFF_PEAK")&&(offer.localStartMinute()==null||offer.localEndMinute()==null||offer.localStartMinute()<0||offer.localEndMinute()>1440||offer.localStartMinute()>=offer.localEndMinute())))
            throw new IllegalArgumentException("Invalid salon offer eligibility.");
        if(!services.isEmpty() && db.queryForObject("select count(*) from shop_services where shop_id=? and id=any(?::bigint[]) and status='ACTIVE'",Long.class,shop,"{"+String.join(",",services.stream().map(String::valueOf).toList())+"}")!=services.size()) throw new IllegalArgumentException("Offer services must belong to this shop and be active.");
        db.update("update salon_offers set code=?,name=?,kind=?,discount_bps=?,discount_paise=?,required_services=?::bigint[],weekday=?,local_start_minute=?,local_end_minute=?,minimum_service_paise=?,budget_paise=?,max_redemptions=?,starts_at=?,ends_at=?,updated_at=now() where id=? and shop=?",
            offer.code().toUpperCase(Locale.ROOT),offer.name().strip(),offer.kind(),offer.discountBps(),offer.discountPaise(),"{"+String.join(",",services.stream().map(String::valueOf).toList())+"}",offer.weekday(),offer.localStartMinute(),offer.localEndMinute(),offer.minimumServicePaise(),offer.budgetPaise(),offer.maxRedemptions(),Timestamp.from(offer.startsAt()),Timestamp.from(offer.endsAt()),id,shop);
        return db.queryForMap("select id,shop,code,name,kind,status,budget_paise,starts_at,ends_at,updated_at from salon_offers where id=?",id);
    }

    @Transactional(readOnly=true)
    Applied quote(String raw,long shop,long customer,List<Long> services,Instant start,PricingEngine.Breakdown current) {
        if (raw==null || raw.isBlank()) return new Applied(0,0,current);
        var rows=db.queryForList("""
            select o.*,coalesce(a.timezone,'Asia/Kolkata') timezone from salon_offers o left join shop_addresses a on a.shop_id=o.shop
            where o.shop=? and o.code=? and o.status='ACTIVE' and o.starts_at<=now() and o.ends_at>now()
              and o.budget_paise>o.reserved_paise+o.spent_paise
              and (select count(*) from salon_offer_redemptions r where r.offer=o.id and r.status in ('RESERVED','CONSUMED'))<o.max_redemptions
              and not exists(select 1 from salon_offer_redemptions r where r.offer=o.id and r.customer=? and r.status in ('RESERVED','CONSUMED'))
            """,shop,raw.strip().toUpperCase(Locale.ROOT),customer);
        if(rows.isEmpty()) throw new ConflictException("Salon offer is unavailable or already used.");
        var row=rows.getFirst();
        long gross=current.serviceAmountPaise();
        if(gross<((Number)row.get("minimum_service_paise")).longValue()) throw new ConflictException("Minimum service value not met.");
        String kind=(String)row.get("kind");
        if("COMBO".equals(kind)) {
            try {
                var required=(Object[])((java.sql.Array)row.get("required_services")).getArray();
                if(!services.containsAll(Arrays.stream(required).map(x->((Number)x).longValue()).toList()))
                    throw new ConflictException("Required combo services are missing.");
            } catch(java.sql.SQLException ex) { throw new IllegalStateException("Invalid combo configuration.",ex); }
        }
        if("FIRST_VISIT".equals(kind)) {
            Long prior=db.queryForObject("select count(*) from gg_visits where shop=? and customer=? and state='DONE'",Long.class,shop,customer);
            if(prior!=null && prior>0) throw new ConflictException("First visit offer is unavailable.");
        }
        var local=start.atZone(ZoneId.of((String)row.get("timezone")));
        if("DAY_SPECIFIC".equals(kind) && local.getDayOfWeek().getValue()!=((Number)row.get("weekday")).intValue())
            throw new ConflictException("Salon offer is unavailable on this day.");
        int minute=local.getHour()*60+local.getMinute();
        if("OFF_PEAK".equals(kind) && (minute<((Number)row.get("local_start_minute")).intValue() ||
            minute>=((Number)row.get("local_end_minute")).intValue()))
            throw new ConflictException("Salon offer is unavailable at this time.");
        long saving=((Number)row.get("discount_paise")).longValue();
        if(saving==0) saving=BigDecimal.valueOf(gross).multiply(BigDecimal.valueOf(((Number)row.get("discount_bps")).longValue()))
            .divide(BigDecimal.valueOf(10000),0,RoundingMode.HALF_UP).longValueExact();
        if(saving<=0 || saving>current.salonAmountPaise()) throw new ConflictException("Salon discount exceeds the salon-funded amount.");
        return new Applied(((Number)row.get("id")).longValue(),saving,current.salonFundedDiscount(saving));
    }

    @Transactional
    void reserve(long offer,long customer,UUID visit,long saving) {
        if(offer==0) return;
        var row=db.queryForMap("select budget_paise,reserved_paise,spent_paise,max_redemptions,status,starts_at<=now() started,ends_at>now() open from salon_offers where id=? for update",offer);
        Long count=db.queryForObject("select count(*) from salon_offer_redemptions where offer=? and status in ('RESERVED','CONSUMED')",Long.class,offer);
        long used=((Number)row.get("reserved_paise")).longValue()+((Number)row.get("spent_paise")).longValue();
        if(!"ACTIVE".equals(row.get("status")) || !Boolean.TRUE.equals(row.get("started")) || !Boolean.TRUE.equals(row.get("open")) ||
            used+saving>((Number)row.get("budget_paise")).longValue() || count==null || count>=((Number)row.get("max_redemptions")).longValue())
            throw new ConflictException("Salon offer budget or redemption limit reached.");
        db.update("insert into salon_offer_redemptions(offer,customer,visit,savings_paise,status) values(?,?,?,?,'RESERVED')",offer,customer,visit,saving);
        db.update("update salon_offers set reserved_paise=reserved_paise+?,updated_at=now() where id=?",saving,offer);
        db.update("update gg_visits set salon_offer_id=?,salon_offer_savings_paise=? where id=? and not pricing_locked",offer,saving,visit);
    }

    @Transactional void complete(UUID visit) { transition(visit,"CONSUMED"); }
    @Transactional void release(UUID visit) { transition(visit,"RELEASED"); }
    @Scheduled(fixedDelay=60000)
    @Transactional
    public void releaseExpired() {
        var visits=db.queryForList("""
            select r.visit from salon_offer_redemptions r join gg_visits v on v.id=r.visit
            where r.status='RESERVED' and v.state in ('EXPIRED','CANCELLED','DECLINED','NO_SHOW')
            order by r.created_at limit 100 for update of r skip locked
            """);
        for(var row:visits) transition((UUID)row.get("visit"),"RELEASED");
    }
    private void transition(UUID visit,String next) {
        var rows=db.queryForList("select offer,savings_paise from salon_offer_redemptions where visit=? and status='RESERVED' for update",visit);
        if(rows.isEmpty()) return;
        var row=rows.getFirst(); long offer=((Number)row.get("offer")).longValue(), saving=((Number)row.get("savings_paise")).longValue();
        if("CONSUMED".equals(next)) db.update("update salon_offers set reserved_paise=reserved_paise-?,spent_paise=spent_paise+?,updated_at=now() where id=?",saving,saving,offer);
        else db.update("update salon_offers set reserved_paise=reserved_paise-?,updated_at=now() where id=?",saving,offer);
        db.update("update salon_offer_redemptions set status=?,updated_at=now() where visit=? and status='RESERVED'",next,visit);
    }
}
