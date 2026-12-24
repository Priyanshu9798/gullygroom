package com.gullygroom.operations;

import java.security.SecureRandom;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CustomerReferrals {
    private static final String ALPHABET="ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private final JdbcTemplate db;
    private final SalonAccess access;
    private final SecureRandom random=new SecureRandom();
    public CustomerReferrals(JdbcTemplate db,SalonAccess access){this.db=db;this.access=access;}

    public void validateForRegistration(String code, String role) {
        if (code==null || code.isBlank()) return;
        if (!"CUSTOMER".equals(role) || code.length()>24 || !db.queryForList("""
            select c.customer from customer_referral_codes c join users u on u.id=c.customer
            where c.code=? and u.role='CUSTOMER' and u.account_status='ACTIVE'
            """,code.strip().toUpperCase(Locale.ROOT)).stream().findAny().isPresent())
            throw new org.springframework.security.access.AccessDeniedException("Referral code unavailable.");
    }

    @Transactional
    public void attach(long invitee,String code) {
        if(code==null||code.isBlank()) return;
        String normalized=code.strip().toUpperCase(Locale.ROOT);
        int linked=db.update("""
            insert into customer_referrals(code,referrer,invitee,status)
            select c.code,c.customer,?, 'REGISTERED' from customer_referral_codes c
            join users referrer on referrer.id=c.customer and referrer.role='CUSTOMER' and referrer.account_status='ACTIVE'
            join users new_user on new_user.id=? and new_user.role='CUSTOMER'
            where c.code=? and c.customer<>?
            on conflict(invitee) do nothing
            """,invitee,invitee,normalized,invitee);
        if(linked!=1) throw new org.springframework.security.access.AccessDeniedException("Referral code unavailable.");
    }

    @Transactional
    Map<String,Object> mine() {
        long customer=access.customer();
        db.update("""
            update customer_referrals r set status=case when p.reward_paise is null or p.dispute_window_days is null
              then 'REWARD_POLICY_REQUIRED' else 'WAITING_DISPUTE_WINDOW' end,updated_at=now()
            from customer_referral_policy p where p.singleton=true and r.referrer=? and r.status='DISPUTED'
              and not exists(select from payment_disputes d where d.visit=r.first_completed_visit
                and d.status in ('OPEN','UNDER_REVIEW','ACTION_REQUIRED'))
            """,customer);
        db.update("""
            update customer_referrals r set status='REWARD_ELIGIBLE',updated_at=now()
            from customer_referral_policy p where p.singleton=true and r.referrer=? and r.status='WAITING_DISPUTE_WINDOW'
              and p.reward_paise is not null and p.dispute_window_days is not null
              and r.completed_at + make_interval(days=>p.dispute_window_days)<=now()
              and not exists(select from payment_disputes d where d.visit=r.first_completed_visit
                and d.status in ('OPEN','UNDER_REVIEW','ACTION_REQUIRED'))
            """,customer);
        var rows=db.queryForList("select code from customer_referral_codes where customer=?",customer);
        String code=rows.isEmpty()?createCode(customer):(String)rows.getFirst().get("code");
        var policy=db.queryForMap("select reward_paise,dispute_window_days from customer_referral_policy where singleton=true");
        var response=new LinkedHashMap<String,Object>();
        response.put("code",code);
        response.put("rewardConfigured",policy.get("reward_paise")!=null && policy.get("dispute_window_days")!=null);
        response.put("rewardAmountPaise",policy.get("reward_paise"));
        response.put("disputeWindowDays",policy.get("dispute_window_days"));
        response.put("eligibleReferrals",db.queryForObject("select count(*) from customer_referrals where referrer=? and status='REWARD_ELIGIBLE'",Long.class,customer));
        return response;
    }

    @Transactional
    void completedVisit(UUID visit) {
        db.update("""
            update customer_referrals r set first_completed_visit=?,completed_at=now(),
              status=case when exists(select from payment_disputes d where d.visit=? and d.status in ('OPEN','UNDER_REVIEW','ACTION_REQUIRED')) then 'DISPUTED'
                when p.reward_paise is null or p.dispute_window_days is null then 'REWARD_POLICY_REQUIRED'
                else 'WAITING_DISPUTE_WINDOW' end, updated_at=now()
            from gg_visits v cross join customer_referral_policy p
            where v.id=? and v.state='DONE' and p.singleton=true and r.invitee=v.customer
              and r.first_completed_visit is null
            """,visit,visit,visit);
    }

    private String createCode(long customer) {
        for(int attempt=0;attempt<10;attempt++) {
            StringBuilder code=new StringBuilder("GG");
            for(int i=0;i<8;i++) code.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
            int added=db.update("insert into customer_referral_codes(customer,code) values(?,?) on conflict(customer) do nothing",customer,code.toString());
            if(added==1) return code.toString();
            var existing=db.queryForList("select code from customer_referral_codes where customer=?",customer);
            if(!existing.isEmpty()) return (String)existing.getFirst().get("code");
        }
        throw new IllegalStateException("Could not allocate referral code.");
    }
}
