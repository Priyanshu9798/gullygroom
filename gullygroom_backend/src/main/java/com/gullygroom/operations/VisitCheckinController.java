package com.gullygroom.operations;

import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/visits")
class VisitCheckinController {
    private final VisitCheckinOtp otp;
    VisitCheckinController(VisitCheckinOtp otp) { this.otp=otp; }
    @PostMapping("/{id}/checkin-otp")
    Map<String,Object> issue(@PathVariable UUID id) { return otp.issue(id); }
}
