package com.gullygroom.operations;

import java.security.SecureRandom;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SalonReferrals {
    private static final String ALPHABET="ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private final JdbcTemplate db; private final SalonAccess access; private final SecureRandom random=new SecureRandom();
    public SalonReferrals(JdbcTemplate db,SalonAccess access){this.db=db;this.access=access;}
    @Transactional
    Map<String,Object> mine(long shop){
        access.owner(shop);
        var existing=db.queryForList("select code from salon_referral_codes where shop=?",shop);
        String code=existing.isEmpty()?create(shop):(String)existing.getFirst().get("code");
        db.update("update salon_referrals r set status=case when r.genuine_completed_bookings>=10 then case when p.reward_paise is null then 'REWARD_POLICY_REQUIRED' else 'REWARD_ELIGIBLE' end else 'ELIGIBLE' end,updated_at=now() from salon_referral_policy p where p.singleton=true and r.referrer_shop=? and r.status='REGISTERED'",shop);
        var policy=db.queryForMap("select reward_paise from salon_referral_policy where singleton=true");
        return Map.of("code",code,"rewardConfigured",policy.get("reward_paise")!=null,"rewardAmountPaise",policy.get("reward_paise")==null?0:policy.get("reward_paise"),"eligibleReferrals",db.queryForObject("select count(*) from salon_referrals where referrer_shop=? and status in ('ELIGIBLE','REWARD_ELIGIBLE')",Long.class,shop));
    }
    public void validateForRegistration(String raw){if(raw==null||raw.isBlank())return;String code=raw.strip().toUpperCase(Locale.ROOT);if(code.length()>24||db.queryForList("select 1 from salon_referral_codes c join shops s on s.id=c.shop join users u on u.id=s.owner_user_id where c.code=? and u.role='OWNER' and u.account_status='ACTIVE'",code).isEmpty())throw new org.springframework.security.access.AccessDeniedException("Salon referral code unavailable.");}
    @Transactional
    void attach(long shop,String raw){if(raw==null||raw.isBlank())return;String code=raw.strip().toUpperCase(Locale.ROOT);int count=db.update("insert into salon_referrals(code,referrer_shop,referred_shop,status) select code,shop,?,'REGISTERED' from salon_referral_codes where code=? and shop<>? on conflict(referred_shop) do nothing",shop,code,shop);if(count!=1)throw new org.springframework.security.access.AccessDeniedException("Salon referral code unavailable.");}
    @Transactional
    public void attachOwner(long owner,String raw){if(raw==null||raw.isBlank())return;String code=raw.strip().toUpperCase(Locale.ROOT);db.update("insert into salon_referrals(code,referrer_shop,referred_shop,status) select c.code,c.shop,s.id,'REGISTERED' from salon_referral_codes c join shops s on s.owner_user_id=? where c.code=? and c.shop<>s.id on conflict(referred_shop) do nothing",owner,code);}
    @Transactional
    void completed(UUID visit){db.update("""
        update salon_referrals r set genuine_completed_bookings=r.genuine_completed_bookings+1,
          status=case when r.genuine_completed_bookings+1<10 then 'REGISTERED'
            when p.reward_paise is null then 'REWARD_POLICY_REQUIRED' else 'REWARD_ELIGIBLE' end,updated_at=now()
        from gg_visits v cross join salon_referral_policy p where v.id=? and v.state='DONE' and p.singleton=true
          and r.referred_shop=v.shop and v.source='ONLINE' and v.customer is not null
          and v.payment_mode in ('SPLIT','FULL_ONLINE')
          and exists(select from visit_attempts a where a.visit=v.id and a.status='CAPTURED')
          and not exists(select from payment_disputes d where d.visit=v.id and d.status in ('OPEN','UNDER_REVIEW','ACTION_REQUIRED'))
          and not exists(select from visit_refunds f where f.visit=v.id and f.status in ('QUEUED','PENDING','REVIEW'))
        """,visit);}
    private String create(long shop){for(int a=0;a<10;a++){StringBuilder c=new StringBuilder("GS");for(int i=0;i<8;i++)c.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));if(db.update("insert into salon_referral_codes(shop,code) values(?,?) on conflict(shop) do nothing",shop,c.toString())==1)return c.toString();var row=db.queryForList("select code from salon_referral_codes where shop=?",shop);if(!row.isEmpty())return (String)row.getFirst().get("code");}throw new IllegalStateException("Could not allocate salon referral code.");}
}

