package com.gullygroom.operations;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/referrals")
@PreAuthorize("hasRole('ADMIN')")
class CustomerReferralAdminController {
    record Policy(@Positive Long rewardPaise,@Min(1) @Max(365) Integer disputeWindowDays) {}
    private final JdbcTemplate db;
    CustomerReferralAdminController(JdbcTemplate db){this.db=db;}
    @GetMapping
    Object get(){return db.queryForMap("select reward_paise,dispute_window_days,updated_by,updated_at from customer_referral_policy where singleton=true");}
    @PutMapping
    Object update(@AuthenticationPrincipal Jwt jwt,@Valid @RequestBody Policy p){
        if(p.rewardPaise()==null||p.disputeWindowDays()==null) throw new IllegalArgumentException("Reward amount and dispute window must be configured together.");
        db.update("update customer_referral_policy set reward_paise=?,dispute_window_days=?,updated_by=?,updated_at=now() where singleton=true",p.rewardPaise(),p.disputeWindowDays(),Long.parseLong(jwt.getSubject()));
        return get();
    }
    @GetMapping("/salon")
    Object salon(){return db.queryForMap("select reward_paise,updated_by,updated_at from salon_referral_policy where singleton=true");}
    @PutMapping("/salon")
    Object updateSalon(@AuthenticationPrincipal Jwt jwt,@RequestBody SalonReward p){if(p.rewardPaise()==null||p.rewardPaise()<=0)throw new IllegalArgumentException("Reward amount must be a positive paise value.");db.update("update salon_referral_policy set reward_paise=?,updated_by=?,updated_at=now() where singleton=true",p.rewardPaise(),Long.parseLong(jwt.getSubject()));return salon();}
    record SalonReward(Long rewardPaise) {}
}
