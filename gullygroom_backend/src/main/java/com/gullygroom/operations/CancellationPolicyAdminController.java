package com.gullygroom.operations;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/cancellation-policy")
@PreAuthorize("hasRole('ADMIN')")
class CancellationPolicyAdminController {

    record Update(@PositiveOrZero @Max(10080) int freeBeforeMinutes,
        @PositiveOrZero @Max(100_000_000) long lateDeductionPaise,
        @NotBlank @Size(max=300) String reason) {}

    private final CancellationPolicyService policies;

    CancellationPolicyAdminController(CancellationPolicyService policies) {
        this.policies = policies;
    }

    @GetMapping
    List<Map<String, Object>> list() {
        return policies.policies();
    }

    @GetMapping("/history")
    List<Map<String, Object>> history(@RequestParam(required=false) Long shop,
        @RequestParam(defaultValue="50") int limit) {
        return policies.history(shop, limit);
    }

    @PutMapping("/global")
    CancellationPolicyService.Policy global(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Update input) {
        return policies.update(null, input.freeBeforeMinutes(), input.lateDeductionPaise(),
            Long.parseLong(jwt.getSubject()), input.reason());
    }

    @PutMapping("/shops/{shopId}")
    CancellationPolicyService.Policy shop(@AuthenticationPrincipal Jwt jwt, @PathVariable long shopId,
        @Valid @RequestBody Update input) {
        return policies.update(shopId, input.freeBeforeMinutes(), input.lateDeductionPaise(),
            Long.parseLong(jwt.getSubject()), input.reason());
    }
}
