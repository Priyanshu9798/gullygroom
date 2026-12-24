package com.gullygroom.operations;

import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/owner/shops/{shopId}/referrals")
class SalonReferralController {
    private final SalonReferrals referrals;
    SalonReferralController(SalonReferrals referrals){this.referrals=referrals;}
    @GetMapping Map<String,Object> mine(@PathVariable long shopId){return referrals.mine(shopId);}
}
