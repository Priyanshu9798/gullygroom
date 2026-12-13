package com.gullygroom.shop;

import com.gullygroom.common.api.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin Salons", description = "Administrator salon verification and moderation")
@SecurityRequirement(name = "bearerAuth")
public class AdminShopController {

    private final ShopAdminService adminService;

    public AdminShopController(ShopAdminService adminService) {
        this.adminService = adminService;
    }

    @GetMapping("/shops")
    @Operation(summary = "List salons for administration")
    public PageResponse<ShopDtos.OwnerShopResponse> list(
            @RequestParam(required = false) ShopStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return adminService.listShops(status, page, size);
    }

    @GetMapping("/shops/{shopId}")
    @Operation(summary = "Get a salon for administrator review")
    public ShopDtos.OwnerShopResponse get(@PathVariable Long shopId) {
        return adminService.getShop(shopId);
    }

    @PostMapping("/shops/{shopId}/approve")
    @Operation(summary = "Approve a pending salon")
    public ShopDtos.OwnerShopResponse approve(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long shopId,
            @Valid @RequestBody ShopDtos.AdminDecisionRequest request
    ) {
        return adminService.approveShop(adminId(jwt), shopId, request.reason());
    }

    @PostMapping("/shops/{shopId}/reject")
    @Operation(summary = "Reject a pending salon")
    public ShopDtos.OwnerShopResponse reject(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long shopId,
            @Valid @RequestBody ShopDtos.AdminDecisionRequest request
    ) {
        return adminService.rejectShop(adminId(jwt), shopId, request.reason());
    }

    @PostMapping("/shops/{shopId}/suspend")
    @Operation(summary = "Suspend an active or paused salon")
    public ShopDtos.OwnerShopResponse suspend(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long shopId,
            @Valid @RequestBody ShopDtos.AdminDecisionRequest request
    ) {
        return adminService.suspendShop(adminId(jwt), shopId, request.reason());
    }

    @PostMapping("/shops/{shopId}/restore")
    @Operation(summary = "Restore a suspended salon")
    public ShopDtos.OwnerShopResponse restore(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long shopId,
            @Valid @RequestBody(required = false) ShopDtos.AdminDecisionRequest request
    ) {
        String reason = request != null ? request.reason() : "Restored by administrator";
        ShopStatus restoreTo = request != null ? request.restoreToStatus() : ShopStatus.ACTIVE;
        return adminService.restoreShop(adminId(jwt), shopId, restoreTo, reason);
    }

    @GetMapping("/shops/{shopId}/status-history")
    @Operation(summary = "Get a salon lifecycle history")
    public List<ShopDtos.StatusHistoryResponse> statusHistory(@PathVariable Long shopId) {
        return adminService.getStatusHistory(shopId);
    }

    @PostMapping("/amenities")
    @Operation(summary = "Create an amenity in the administrator catalogue")
    public ShopDtos.AmenityResponse createAmenity(
            @Valid @RequestBody ShopDtos.CreateAmenityRequest request
    ) {
        return adminService.createAmenity(request);
    }

    @PatchMapping("/amenities/{amenityId}")
    @Operation(summary = "Update an amenity in the administrator catalogue")
    public ShopDtos.AmenityResponse updateAmenity(
            @PathVariable Long amenityId,
            @Valid @RequestBody ShopDtos.UpdateAmenityRequest request
    ) {
        return adminService.updateAmenity(amenityId, request);
    }

    private static Long adminId(Jwt jwt) {
        return Long.parseLong(jwt.getSubject());
    }
}
