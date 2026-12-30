package com.gullygroom.operations;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import com.gullygroom.auth.mfa.AdminMfaService;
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
@RequestMapping("/api/v1/admin/pricing")
@PreAuthorize("hasRole('ADMIN')")
class PricingAdminController {

    record Update(
        @PositiveOrZero Long expectedRevision,
        @NotNull PricingEngine.Model model,
        @NotNull PricingEngine.PaymentMode paymentMode,
        @PositiveOrZero @Max(100_000_000) long customerFeePaise,
        @PositiveOrZero @Max(100_000_000) long commissionMinimumPaise,
        @PositiveOrZero @Max(10_000) int commissionRateBps,
        @PositiveOrZero @Max(100_000_000) long combinedMinimumPaise,
        @PositiveOrZero @Max(10_000) int customerAllocationBps,
        @PositiveOrZero @Max(2_000_000_000) long minimumServicePaise,
        @NotBlank @Size(max=300) String reason
    ) {}

    private final PricingService pricing;
    private final AdminMfaService mfa;

    PricingAdminController(PricingService pricing, AdminMfaService mfa) {
        this.pricing = pricing;
        this.mfa = mfa;
    }

    @GetMapping
    List<PricingEngine.Policy> list() {
        return pricing.list();
    }

    @GetMapping("/history")
    List<Map<String, Object>> history(
        @RequestParam(required=false) Long shop,
        @RequestParam(defaultValue="50") int limit
    ) {
        return pricing.history(shop, limit);
    }

    @PutMapping("/global")
    PricingEngine.Policy updateGlobal(
        @AuthenticationPrincipal Jwt jwt,
        @Valid @RequestBody Update input
    ) {
        mfa.requireFreshMfa(jwt);
        return pricing.update(null, Long.parseLong(jwt.getSubject()), input);
    }

    @PutMapping("/shops/{shopId}")
    PricingEngine.Policy updateShop(
        @AuthenticationPrincipal Jwt jwt,
        @PathVariable long shopId,
        @Valid @RequestBody Update input
    ) {
        mfa.requireFreshMfa(jwt);
        return pricing.update(shopId, Long.parseLong(jwt.getSubject()), input);
    }
}
