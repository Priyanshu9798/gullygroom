package com.gullygroom.shop;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/owner/shops")
@PreAuthorize("hasRole('OWNER')")
@Tag(name = "Owner Salons", description = "Owner-scoped salon registration and management")
@SecurityRequirement(name = "bearerAuth")
public class OwnerShopController {

    private final ShopOwnerService ownerService;

    public OwnerShopController(ShopOwnerService ownerService) {
        this.ownerService = ownerService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a salon draft")
    public ShopDtos.OwnerShopResponse create(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody ShopDtos.CreateShopRequest request
    ) {
        return ownerService.createShop(ownerId(jwt), request);
    }

    @GetMapping
    @Operation(summary = "List salons owned by the authenticated owner")
    public List<ShopDtos.OwnerShopResponse> list(@AuthenticationPrincipal Jwt jwt) {
        return ownerService.listMyShops(ownerId(jwt));
    }

    @GetMapping("/{shopId}")
    @Operation(summary = "Get an owned salon")
    public ShopDtos.OwnerShopResponse get(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long shopId
    ) {
        return ownerService.getMyShop(ownerId(jwt), shopId);
    }

    @PatchMapping("/{shopId}")
    @Operation(summary = "Update an owned salon profile")
    public ShopDtos.OwnerShopResponse update(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long shopId,
            @Valid @RequestBody ShopDtos.UpdateShopRequest request
    ) {
        return ownerService.updateShop(ownerId(jwt), shopId, request);
    }

    @PutMapping("/{shopId}/address")
    @Operation(summary = "Create or replace an owned salon address")
    public ShopDtos.AddressResponse putAddress(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long shopId,
            @Valid @RequestBody ShopDtos.AddressRequest request
    ) {
        return ownerService.putAddress(ownerId(jwt), shopId, request);
    }

    @GetMapping("/{shopId}/business-hours")
    @Operation(summary = "Get owned salon weekly business hours")
    public List<ShopDtos.DayBusinessHoursDto> getBusinessHours(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long shopId
    ) {
        return ownerService.getBusinessHours(ownerId(jwt), shopId);
    }

    @PutMapping("/{shopId}/business-hours")
    @Operation(summary = "Replace owned salon weekly business hours")
    public List<ShopDtos.DayBusinessHoursDto> putBusinessHours(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long shopId,
            @Valid @RequestBody ShopDtos.PutBusinessHoursRequest request
    ) {
        return ownerService.putBusinessHours(ownerId(jwt), shopId, request);
    }

    @PostMapping("/{shopId}/holidays")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a special-date closure or override")
    public ShopDtos.HolidayResponse createHoliday(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long shopId,
            @Valid @RequestBody ShopDtos.HolidayRequest request
    ) {
        return ownerService.createHoliday(ownerId(jwt), shopId, request);
    }

    @GetMapping("/{shopId}/holidays")
    @Operation(summary = "List owned salon special-date overrides")
    public List<ShopDtos.HolidayResponse> listHolidays(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long shopId
    ) {
        return ownerService.listHolidays(ownerId(jwt), shopId);
    }

    @PatchMapping("/{shopId}/holidays/{holidayId}")
    @Operation(summary = "Update a special-date override")
    public ShopDtos.HolidayResponse updateHoliday(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long shopId,
            @PathVariable UUID holidayId,
            @Valid @RequestBody ShopDtos.HolidayRequest request
    ) {
        return ownerService.updateHoliday(ownerId(jwt), shopId, holidayId, request);
    }

    @DeleteMapping("/{shopId}/holidays/{holidayId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete a special-date override")
    public void deleteHoliday(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long shopId,
            @PathVariable UUID holidayId, @org.springframework.web.bind.annotation.RequestParam java.time.Instant revision
    ) {
        ownerService.deleteHoliday(ownerId(jwt), shopId, holidayId, revision);
    }

    @PutMapping("/{shopId}/amenities")
    @Operation(summary = "Replace amenities selected for an owned salon")
    public List<ShopDtos.AmenityResponse> putAmenities(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long shopId,
            @Valid @RequestBody ShopDtos.PutAmenitiesRequest request
    ) {
        return ownerService.putAmenities(ownerId(jwt), shopId, request);
    }

    @GetMapping("/{shopId}/policies")
    @Operation(summary = "Get owned salon booking policy")
    public ShopDtos.PolicyResponse getPolicy(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long shopId
    ) {
        return ownerService.getPolicy(ownerId(jwt), shopId);
    }

    @PutMapping("/{shopId}/policies")
    @Operation(summary = "Create or replace owned salon booking policy")
    public ShopDtos.PolicyResponse putPolicy(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long shopId,
            @Valid @RequestBody ShopDtos.PolicyRequest request
    ) {
        return ownerService.putPolicy(ownerId(jwt), shopId, request);
    }

    @PostMapping("/{shopId}/submit")
    @Operation(summary = "Submit an owned salon for administrator review")
    public ShopDtos.OwnerShopResponse submit(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long shopId
    ) {
        return ownerService.submitForApproval(ownerId(jwt), shopId);
    }

    @PostMapping("/{shopId}/pause")
    @Operation(summary = "Pause new bookings for an owned active salon")
    public ShopDtos.OwnerShopResponse pause(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long shopId
    ) {
        return ownerService.pauseShop(ownerId(jwt), shopId);
    }

    @PostMapping("/{shopId}/resume")
    @Operation(summary = "Resume an owned paused salon")
    public ShopDtos.OwnerShopResponse resume(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long shopId
    ) {
        return ownerService.resumeShop(ownerId(jwt), shopId);
    }

    @PostMapping("/{shopId}/archive")
    @Operation(summary = "Archive an eligible owned salon")
    public ShopDtos.OwnerShopResponse archive(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long shopId,
            @Valid @RequestBody(required = false) ShopDtos.AdminDecisionRequest request
    ) {
        String reason = request != null ? request.reason() : null;
        return ownerService.archiveShop(ownerId(jwt), shopId, reason);
    }

    private static Long ownerId(Jwt jwt) {
        return Long.parseLong(jwt.getSubject());
    }
}
