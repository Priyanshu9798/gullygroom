package com.gullygroom.operations;

import com.gullygroom.common.exception.ConflictException;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.annotation.Transactional;
import java.sql.Timestamp;

@Service
class OfferCampaigns {
    record Applied(long campaign, long savingsPaise, PricingEngine.Breakdown pricing) {}
    record NewCampaign(String code,String name,String benefit,long budgetPaise,java.time.Instant startsAt,java.time.Instant endsAt,int maxRedemptions,String status) {}
    private final JdbcTemplate db;
    OfferCampaigns(JdbcTemplate db){this.db=db;}

    @Transactional
    Map<String,Object> create(NewCampaign c,long admin) {
        if(c.code()==null||!c.code().matches("[A-Za-z0-9_-]{3,24}")||c.name()==null||c.name().isBlank()||c.name().length()>120||!("CUSTOMER_FEE_WAIVER".equals(c.benefit())||"COMMISSION_WAIVER".equals(c.benefit()))||c.budgetPaise()<=0||c.maxRedemptions()<=0||c.startsAt()==null||c.endsAt()==null||!c.endsAt().isAfter(c.startsAt())||!("DRAFT".equals(c.status())||"ACTIVE".equals(c.status()))) throw new IllegalArgumentException("Campaign configuration is invalid.");
        return db.queryForMap("insert into offer_campaigns(code,name,benefit,budget_paise,starts_at,ends_at,max_redemptions,status,created_by) values(?,?,?,?,?,?,?,?,?) returning id,code,name,benefit,budget_paise,reserved_paise,spent_paise,starts_at,ends_at,max_redemptions,status,created_at",c.code().toUpperCase(Locale.ROOT),c.name().strip(),c.benefit(),c.budgetPaise(),Timestamp.from(c.startsAt()),Timestamp.from(c.endsAt()),c.maxRedemptions(),c.status(),admin);
    }

    @Transactional(readOnly=true)
    Applied quote(String rawCode,long customer,PricingEngine.Breakdown current) {
        if(rawCode==null||rawCode.isBlank()) return new Applied(0,0,current);
        String code=rawCode.strip().toUpperCase(Locale.ROOT);
        var rows=db.queryForList("""
            select id,benefit from offer_campaigns where code=? and status='ACTIVE'
            and starts_at<=now() and ends_at>now() and budget_paise>reserved_paise+spent_paise
            and (select count(*) from offer_redemptions r where r.campaign=offer_campaigns.id and r.status in ('RESERVED','CONSUMED'))<max_redemptions
            and not exists(select from offer_redemptions r where r.campaign=offer_campaigns.id and r.customer=? and r.status in ('RESERVED','CONSUMED'))
            """,code,customer);
        if(rows.isEmpty()) throw new ConflictException("Offer is unavailable or already used.");
        var campaign=rows.getFirst();
        var benefit=(String)campaign.get("benefit");
        long saving;
        PricingEngine.Breakdown adjusted;
        if("CUSTOMER_FEE_WAIVER".equals(benefit)) { saving=current.customerFeePaise(); adjusted=current.waiveCustomerFee(); }
        else { saving=current.commissionPaise(); adjusted=current.waiveSalonCommission(); }
        if(saving<=0) throw new ConflictException("Offer does not apply to this booking.");
        return new Applied(((Number)campaign.get("id")).longValue(),saving,adjusted);
    }

    @Transactional
    void reserve(long campaign,long customer,UUID visit,long savings) {
        if(campaign==0) return;
        var row=db.queryForMap("select budget_paise,reserved_paise,spent_paise,max_redemptions,status,starts_at<=now() started,ends_at>now() open from offer_campaigns where id=? for update",campaign);
        long used=((Number)row.get("reserved_paise")).longValue()+((Number)row.get("spent_paise")).longValue();
        long count=db.queryForObject("select count(*) from offer_redemptions where campaign=? and status in ('RESERVED','CONSUMED')",Long.class,campaign);
        if(!"ACTIVE".equals(row.get("status"))||!Boolean.TRUE.equals(row.get("started"))||!Boolean.TRUE.equals(row.get("open"))||used+savings>((Number)row.get("budget_paise")).longValue()||count>=((Number)row.get("max_redemptions")).longValue())
            throw new ConflictException("Offer budget or redemption limit has been reached.");
        db.update("insert into offer_redemptions(campaign,customer,visit,savings_paise,status) values(?,?,?,?,'RESERVED')",campaign,customer,visit,savings);
        db.update("update offer_campaigns set reserved_paise=reserved_paise+?,updated_at=now() where id=?",savings,campaign);
        db.update("update gg_visits set offer_campaign_id=?,offer_savings_paise=? where id=? and not pricing_locked",campaign,savings,visit);
    }

    @Transactional
    void complete(UUID visit) { transition(visit,"CONSUMED"); }
    @Transactional
    void release(UUID visit) { transition(visit,"RELEASED"); }
    @Scheduled(fixedDelay=60000)
    @Transactional
    public void releaseExpired() {
        var visits=db.queryForList("""
            select r.visit from offer_redemptions r join gg_visits v on v.id=r.visit
            where r.status='RESERVED' and v.state in ('EXPIRED','CANCELLED','DECLINED','NO_SHOW')
            order by r.created_at limit 100 for update of r skip locked
            """);
        for(var row:visits) transition((UUID)row.get("visit"),"RELEASED");
    }
    private void transition(UUID visit,String next) {
        var rows=db.queryForList("select campaign,savings_paise from offer_redemptions where visit=? and status='RESERVED' for update",visit);
        if(rows.isEmpty()) return;
        var row=rows.getFirst(); long campaign=((Number)row.get("campaign")).longValue(); long saving=((Number)row.get("savings_paise")).longValue();
        if("CONSUMED".equals(next)) db.update("update offer_campaigns set reserved_paise=reserved_paise-?,spent_paise=spent_paise+?,updated_at=now() where id=?",saving,saving,campaign);
        else db.update("update offer_campaigns set reserved_paise=reserved_paise-?,updated_at=now() where id=?",saving,campaign);
        db.update("update offer_redemptions set status=?,updated_at=now() where visit=? and status='RESERVED'",next,visit);
    }
}
