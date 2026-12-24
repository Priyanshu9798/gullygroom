package com.gullygroom.operations;

import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/referrals")
class CustomerReferralController {
    private final CustomerReferrals referrals;
    CustomerReferralController(CustomerReferrals referrals){this.referrals=referrals;}
    @GetMapping("/me") Map<String,Object> mine(){return referrals.mine();}
}
