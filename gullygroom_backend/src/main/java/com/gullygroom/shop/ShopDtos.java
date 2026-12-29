package com.gullygroom.shop;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

/**
 * Request and response DTOs for Owner, Public, and Admin salon management APIs.
 */
public final class ShopDtos {

    private ShopDtos() {
    }

    public record CreateShopRequest(
            @NotBlank @Size(max = 120) String name,
            @Size(max = 2000) String description,
            @NotNull ShopType shopType,
            @Email @Size(max = 255) String contactEmail,
            @Size(max = 20) String contactMobile,
            @Size(max = 255) String websiteUrl,
            @Size(max = 100) String businessRegNumber
    ) {
    }

    public record UpdateShopRequest(
            @Size(max = 120) String name,
            @Size(max = 2000) String description,
            ShopType shopType,
            @Email @Size(max = 255) String contactEmail,
            @Size(max = 20) String contactMobile,
            @Size(max = 255) String websiteUrl,
            @Size(max = 100) String businessRegNumber,
            Long version
    ) {
    }

    public record AddressRequest(
            @NotBlank @Size(max = 200) String addressLine1,
            @Size(max = 200) String addressLine2,
            @Size(max = 150) String landmark,
            @NotBlank @Size(max = 100) String locality,
            @NotBlank @Size(max = 100) String city,
            @Size(max = 100) String district,
            @NotBlank @Size(max = 100) String state,
            @NotBlank @Pattern(regexp = "^[0-9]{6}$", message = "Postal code must be a 6-digit PIN code")
            String postalCode,
            @Size(min = 2, max = 2) String countryCode,
            @DecimalMin(value = "-90.0", message = "Latitude must be >= -90")
            @DecimalMax(value = "90.0", message = "Latitude must be <= 90")
            BigDecimal latitude,
            @DecimalMin(value = "-180.0", message = "Longitude must be >= -180")
            @DecimalMax(value = "180.0", message = "Longitude must be <= 180")
            BigDecimal longitude,
            @Size(max = 64) String timezone
    ) {
    }

    public record AddressResponse(
            String addressLine1,
            String addressLine2,
            String landmark,
            String locality,
            String city,
            String district,
            String state,
            String postalCode,
            String countryCode,
            BigDecimal latitude,
            BigDecimal longitude,
            String timezone
    ) {
        public static AddressResponse from(ShopAddress a) {
            if (a == null) return null;
            return new AddressResponse(
                    a.getAddressLine1(), a.getAddressLine2(), a.getLandmark(),
                    a.getLocality(), a.getCity(), a.getDistrict(), a.getState(),
                    a.getPostalCode(), a.getCountryCode(), a.getLatitude(),
                    a.getLongitude(), a.getTimezone());
        }
    }

    public record BusinessIntervalDto(
            @NotNull LocalTime startTime,
            @NotNull LocalTime endTime
    ) {
    }

    public record DayBusinessHoursDto(
            @Min(1) @Max(7) int dayOfWeek,
            boolean closed,
            @Valid List<BusinessIntervalDto> intervals
    ) {
    }

    public record PutBusinessHoursRequest(
            @NotEmpty @Valid List<DayBusinessHoursDto> days
    ) {
    }

    public record HolidayRequest(
            @NotNull LocalDate startDate,
            @NotNull LocalDate endDate,
            boolean closed,
            LocalTime specialOpenTime,
            LocalTime specialCloseTime,
            @NotBlank @Size(max = 300) String reason, java.time.Instant revision
    ) {
    }

    public record HolidayResponse(
            UUID id,
            LocalDate startDate,
            LocalDate endDate,
            boolean closed,
            LocalTime specialOpenTime,
            LocalTime specialCloseTime,
            String reason, java.time.Instant revision
    ) {
        public static HolidayResponse from(ShopHoliday h) {
            return new HolidayResponse(
                    h.getId(), h.getStartDate(), h.getEndDate(), h.isClosed(),
                    h.getSpecialOpenTime(), h.getSpecialCloseTime(), h.getReason(), h.getUpdatedAt());
        }
    }

    public record PutAmenitiesRequest(
            @NotNull List<Long> amenityIds
    ) {
    }

    public record AmenityResponse(
            Long id,
            String code,
            String name,
            boolean active
    ) {
        public static AmenityResponse from(Amenity a) {
            return new AmenityResponse(a.getId(), a.getCode(), a.getName(), a.isActive());
        }
    }

    public record CreateAmenityRequest(
            @NotBlank @Size(max = 50) String code,
            @NotBlank @Size(max = 80) String name
    ) {
    }

    public record UpdateAmenityRequest(
            @Size(max = 80) String name,
            Boolean active
    ) {
    }

    public record PolicyRequest(
            @Min(0) @Max(1440) int minAdvanceMinutes,
            @Min(1) @Max(90) int maxAdvanceDays,
            @Min(0) @Max(168) int freeCancellationHours,
            @Min(0) @Max(120) int cleanupBufferMinutes,
            @Min(0) @Max(60) int lateGraceMinutes,
            boolean walkInsAccepted,
            boolean onlinePaymentAccepted,
            boolean payAtSalonAccepted,
            boolean groupBookingAccepted, @NotNull Long revision, int slotMinutes, boolean reconcile
    ) {
    }

    public record PolicyResponse(
            int minAdvanceMinutes, int maxAdvanceDays, int freeCancellationHours,
            int cleanupBufferMinutes, int lateGraceMinutes, boolean walkInsAccepted,
            boolean onlinePaymentAccepted, boolean payAtSalonAccepted, boolean groupBookingAccepted,
            long revision, int slotMinutes, String legacy
    ) {
        public static PolicyResponse from(Shop s, ShopPolicy p) {
            String previous = s.getBookingRevision() != 0 || p == null ? null :
                    "Previously stored settings: notice " + p.getMinAdvanceMinutes() + " min, window " +
                    p.getMaxAdvanceDays() + " days, cleanup " + p.getCleanupBufferMinutes() +
                    " min, grace " + p.getLateGraceMinutes() + " min, walk-ins " + p.isWalkInsAccepted() +
                    ", groups " + p.isGroupBookingAccepted() + ", online payment " + p.isOnlinePaymentAccepted() +
                    ", salon payment " + p.isPayAtSalonAccepted() + ", free cancellation hours " + p.getFreeCancellationHours();
            return new PolicyResponse(s.getNoticeMinutes(), s.getAdvanceDays(), 0, s.getCleanupFloor(),
                    s.getGraceMinutes(), s.isAllowWalk(), true, true, s.isAllowGroup(),
                    s.getBookingRevision(), s.getSlotMinutes(), previous);
        }
    }

    public record AdminDecisionRequest(
            @NotBlank @Size(max = 500) String reason,
            ShopStatus restoreToStatus
    ) {
    }

    public record StatusHistoryResponse(
            Long id,
            Long actorUserId,
            ShopStatus previousStatus,
            ShopStatus newStatus,
            String reason,
            Instant createdAt
    ) {
        public static StatusHistoryResponse from(ShopStatusHistory h) {
            return new StatusHistoryResponse(
                    h.getId(), h.getActorUserId(), h.getPreviousStatus(),
                    h.getNewStatus(), h.getReason(), h.getCreatedAt());
        }
    }

    public record OwnerShopResponse(
            Long id,
            UUID publicId,
            String name,
            String slug,
            String description,
            ShopType shopType,
            String contactEmail,
            String contactMobile,
            String websiteUrl,
            String businessRegNumber,
            ShopStatus status,
            String latestRejectionReason,
            Instant verifiedAt,
            Long version,
            Instant createdAt,
            Instant updatedAt,
            AddressResponse address,
            PolicyResponse policy,
            List<AmenityResponse> amenities
    ) {
    }

    public record PublicShopSummaryResponse(
            UUID publicId,
            String slug,
            String name,
            String description,
            ShopType shopType,
            String locality,
            String city,
            BigDecimal latitude,
            BigDecimal longitude,
            List<AmenityResponse> amenities,
            com.gullygroom.operations.MediaLibrary.Delivery coverDelivery,
            java.util.Map<Integer,String> cover,
            java.util.Map<String,Object> reputation,
            Long startingPricePaise,
            Long matchingStartingPricePaise,
            String openState
    ) {
    }

    public record PublicShopDetailResponse(
            UUID publicId,
            String slug,
            String name,
            String description,
            ShopType shopType,
            String contactEmail,
            String contactMobile,
            String websiteUrl,
            AddressResponse address,
            List<AmenityResponse> amenities,
            List<DayBusinessHoursDto> businessHours,
            PolicyResponse policy,
            com.gullygroom.operations.MediaLibrary.Delivery coverDelivery, java.util.Map<Integer,String> cover
    ) {
    }
}
