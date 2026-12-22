package com.gullygroom.shop;

import com.gullygroom.common.exception.BusinessRuleException;
import com.gullygroom.common.exception.ConflictException;
import com.gullygroom.common.exception.ResourceNotFoundException;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Owner-scoped salon management service enforcing strict resource ownership.
 */
@Service
public class ShopOwnerService {

    private final ShopRepository shopRepository;
    private final ShopAddressRepository addressRepository;
    private final ShopBusinessHourRepository businessHourRepository;
    private final ShopHolidayRepository holidayRepository;
    private final AmenityRepository amenityRepository;
    private final ShopAmenityRepository shopAmenityRepository;
    private final ShopPolicyRepository policyRepository;
    private final ShopStatusHistoryRepository statusHistoryRepository;
    private final ShopSlugGenerator slugGenerator;
    private final BusinessHoursValidator businessHoursValidator;
    private final EntityManager entityManager;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;

    public ShopOwnerService(
            ShopRepository shopRepository,
            ShopAddressRepository addressRepository,
            ShopBusinessHourRepository businessHourRepository,
            ShopHolidayRepository holidayRepository,
            AmenityRepository amenityRepository,
            ShopAmenityRepository shopAmenityRepository,
            ShopPolicyRepository policyRepository,
            ShopStatusHistoryRepository statusHistoryRepository,
            ShopSlugGenerator slugGenerator,
            BusinessHoursValidator businessHoursValidator,
            EntityManager entityManager,
            Clock clock,
            PlatformTransactionManager transactionManager
    ) {
        this.shopRepository = shopRepository;
        this.addressRepository = addressRepository;
        this.businessHourRepository = businessHourRepository;
        this.holidayRepository = holidayRepository;
        this.amenityRepository = amenityRepository;
        this.shopAmenityRepository = shopAmenityRepository;
        this.policyRepository = policyRepository;
        this.statusHistoryRepository = statusHistoryRepository;
        this.slugGenerator = slugGenerator;
        this.businessHoursValidator = businessHoursValidator;
        this.entityManager = entityManager;
        this.clock = clock;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    /**
     * Each attempt runs in its own transaction so a unique-slug collision can roll back
     * and be retried. A retry inside one {@code @Transactional} method would be marked rollback-only.
     */
    public ShopDtos.OwnerShopResponse createShop(Long ownerUserId, ShopDtos.CreateShopRequest req) {
        String baseSlug = slugGenerator.baseSlug(req.name());
        String candidateSlug = shopRepository.existsBySlug(baseSlug)
                ? slugGenerator.withRandomSuffix(baseSlug)
                : baseSlug;

        for (int attempt = 0; attempt < 5; attempt++) {
            final String slug = candidateSlug;
            try {
                return transactionTemplate.execute(status -> insertDraftShop(ownerUserId, req, slug));
            } catch (DataIntegrityViolationException ex) {
                candidateSlug = slugGenerator.withRandomSuffix(baseSlug);
            }
        }
        throw new ConflictException("Could not allocate a unique salon slug. Please retry.");
    }

    @Transactional(readOnly = true)
    public List<ShopDtos.OwnerShopResponse> listMyShops(Long ownerUserId) {
        return shopRepository.findByOwnerUserIdOrderByCreatedAtDesc(ownerUserId).stream()
                .map(this::assembleOwnerResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public ShopDtos.OwnerShopResponse getMyShop(Long ownerUserId, Long shopId) {
        Shop shop = requireOwnedShop(shopId, ownerUserId);
        return assembleOwnerResponse(shop);
    }

    @Transactional
    public ShopDtos.OwnerShopResponse updateShop(
            Long ownerUserId,
            Long shopId,
            ShopDtos.UpdateShopRequest req
    ) {
        Shop shop = requireOwnedShop(shopId, ownerUserId);
        if (req.version() != null && !req.version().equals(shop.getVersion())) {
            throw new ConflictException(
                    "Salon was modified by another request. Refresh and retry.");
        }
        if (shop.getStatus() == ShopStatus.SUSPENDED || shop.getStatus() == ShopStatus.ARCHIVED) {
            throw new BusinessRuleException(
                    "Cannot edit salon profile while status is " + shop.getStatus() + ".");
        }

        shop.updateProfile(
                req.name(),
                req.description(),
                req.shopType(),
                req.contactEmail(),
                req.contactMobile(),
                req.websiteUrl(),
                req.businessRegNumber());

        if (shop.getStatus() == ShopStatus.REJECTED) {
            ShopStatus prev = shop.getStatus();
            shop.transitionTo(ShopStatus.DRAFT);
            statusHistoryRepository.save(new ShopStatusHistory(
                    shop.getId(), ownerUserId, prev, ShopStatus.DRAFT,
                    "Owner updated rejected application", clock.instant()));
        }

        shop = shopRepository.saveAndFlush(shop);
        return assembleOwnerResponse(shop);
    }

    @Transactional
    public ShopDtos.AddressResponse putAddress(
            Long ownerUserId,
            Long shopId,
            ShopDtos.AddressRequest req
    ) {
        Shop shop = requireOwnedShop(shopId, ownerUserId);
        if (req.timezone() != null && !req.timezone().isBlank()) {
            try {
                ZoneId.of(req.timezone().trim());
            } catch (DateTimeException ex) {
                throw new BusinessRuleException("Invalid IANA timezone: " + req.timezone());
            }
        }
        boolean hasLat = req.latitude() != null;
        boolean hasLng = req.longitude() != null;
        if (hasLat != hasLng) {
            throw new BusinessRuleException("Latitude and longitude must both be provided, or both omitted.");
        }
        lockCalendar(shopId);
        ShopAddress address = addressRepository.findById(shop.getId())
                .orElseGet(() -> new ShopAddress(shop.getId()));
        String nextZone = req.timezone() == null || req.timezone().isBlank() ? "Asia/Kolkata" : req.timezone().trim();
        if (!nextZone.equals(address.getTimezone())) requireNoReservations(shopId);
        address.update(
                req.addressLine1(), req.addressLine2(), req.landmark(),
                req.locality(), req.city(), req.district(), req.state(),
                req.postalCode(), req.countryCode(), req.latitude(),
                req.longitude(), req.timezone());
        return ShopDtos.AddressResponse.from(addressRepository.save(address));
    }

    @Transactional(readOnly = true)
    public List<ShopDtos.DayBusinessHoursDto> getBusinessHours(Long ownerUserId, Long shopId) {
        requireOwnedShop(shopId, ownerUserId);
        return businessHourRepository.findByShopIdOrderByDayOfWeekAsc(shopId).stream()
                .map(h -> new ShopDtos.DayBusinessHoursDto(
                        h.getDayOfWeek(),
                        h.isClosed(),
                        h.getIntervals().stream()
                                .map(i -> new ShopDtos.BusinessIntervalDto(i.getStartTime(), i.getEndTime()))
                                .toList()))
                .toList();
    }

    @Transactional
    public List<ShopDtos.DayBusinessHoursDto> putBusinessHours(
            Long ownerUserId,
            Long shopId,
            ShopDtos.PutBusinessHoursRequest req
    ) {
        requireOwnedShop(shopId, ownerUserId);
        lockCalendar(shopId);
        businessHoursValidator.validate(req.days());

        businessHourRepository.deleteByShopId(shopId);
        entityManager.flush();

        List<ShopBusinessHour> toSave = req.days().stream()
                .map(day -> {
                    ShopBusinessHour hour = new ShopBusinessHour(
                            shopId, (short) day.dayOfWeek(), day.closed());
                    if (!day.closed() && day.intervals() != null) {
                        for (ShopDtos.BusinessIntervalDto iv : day.intervals()) {
                            hour.addInterval(new ShopBusinessInterval(iv.startTime(), iv.endTime()));
                        }
                    }
                    return hour;
                })
                .toList();

        businessHourRepository.saveAll(toSave);
        validateCalendar(shopId);
        return getBusinessHours(ownerUserId, shopId);
    }

    @Transactional
    public ShopDtos.HolidayResponse createHoliday(
            Long ownerUserId,
            Long shopId,
            ShopDtos.HolidayRequest req
    ) {
        requireOwnedShop(shopId, ownerUserId);
        lockCalendar(shopId);
        validateHolidayRequest(req, shopId, null);

        ShopHoliday holiday = new ShopHoliday(
                UUID.randomUUID(),
                shopId,
                req.startDate(),
                req.endDate(),
                req.closed(),
                req.specialOpenTime(),
                req.specialCloseTime(),
                req.reason());
        holiday = holidayRepository.save(holiday);
        validateCalendar(shopId);
        return ShopDtos.HolidayResponse.from(holiday);
    }

    @Transactional(readOnly = true)
    public List<ShopDtos.HolidayResponse> listHolidays(Long ownerUserId, Long shopId) {
        requireOwnedShop(shopId, ownerUserId);
        return holidayRepository.findByShopIdOrderByStartDateAsc(shopId).stream()
                .map(ShopDtos.HolidayResponse::from)
                .toList();
    }

    @Transactional
    public ShopDtos.HolidayResponse updateHoliday(
            Long ownerUserId,
            Long shopId,
            UUID holidayId,
            ShopDtos.HolidayRequest req
    ) {
        requireOwnedShop(shopId, ownerUserId);
        lockCalendar(shopId);
        ShopHoliday holiday = holidayRepository.findByIdAndShopId(holidayId, shopId)
                .orElseThrow(() -> new ResourceNotFoundException("Holiday override not found."));
        checkHolidayRevision(holiday, req.revision());
        validateHolidayRequest(req, shopId, holidayId);

        holiday.update(
                req.startDate(), req.endDate(), req.closed(),
                req.specialOpenTime(), req.specialCloseTime(), req.reason());
        holiday = holidayRepository.save(holiday);
        validateCalendar(shopId);
        return ShopDtos.HolidayResponse.from(holiday);
    }

    @Transactional
    public void deleteHoliday(Long ownerUserId, Long shopId, UUID holidayId, java.time.Instant revision) {
        requireOwnedShop(shopId, ownerUserId);
        lockCalendar(shopId);
        ShopHoliday holiday = holidayRepository.findByIdAndShopId(holidayId, shopId)
                .orElseThrow(() -> new ResourceNotFoundException("Holiday override not found."));
        checkHolidayRevision(holiday, revision);
        holidayRepository.delete(holiday);
        validateCalendar(shopId);
    }

    @Transactional
    public List<ShopDtos.AmenityResponse> putAmenities(
            Long ownerUserId,
            Long shopId,
            ShopDtos.PutAmenitiesRequest req
    ) {
        requireOwnedShop(shopId, ownerUserId);
        Set<Long> uniqueIds = new HashSet<>(req.amenityIds());
        List<Amenity> activeAmenities = uniqueIds.isEmpty()
                ? List.of()
                : amenityRepository.findByIdInAndActiveTrue(uniqueIds);

        if (activeAmenities.size() != uniqueIds.size()) {
            throw new BusinessRuleException("One or more amenity IDs are invalid or inactive.");
        }

        shopAmenityRepository.deleteByIdShopId(shopId);
        entityManager.flush();

        List<ShopAmenity> mappings = activeAmenities.stream()
                .map(a -> new ShopAmenity(shopId, a.getId()))
                .toList();
        shopAmenityRepository.saveAll(mappings);

        return activeAmenities.stream().map(ShopDtos.AmenityResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public ShopDtos.PolicyResponse getPolicy(Long ownerUserId, Long shopId) {
        Shop shop = requireOwnedShop(shopId, ownerUserId);
        return ShopDtos.PolicyResponse.from(shop, policyRepository.findById(shopId).orElse(null));
    }

    @Transactional
    public ShopDtos.PolicyResponse putPolicy(Long ownerUserId, Long shopId, ShopDtos.PolicyRequest req) {
        Shop shop = requireOwnedShop(shopId, ownerUserId);
        entityManager.refresh(shop, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        if (!ownerUserId.equals(shop.getOwnerUserId()) ||
                java.util.Set.of(ShopStatus.ARCHIVED, ShopStatus.SUSPENDED).contains(shop.getStatus()))
            throw new BusinessRuleException("Salon unavailable.");
        if (!java.util.Objects.equals(req.revision(), shop.getBookingRevision()))
            throw new ConflictException("Policy changed. Reload and review the current rules.");
        if (req.revision() == 0 && !req.reconcile())
            throw new ConflictException("Review previous and effective rules before adopting this policy.");
        if (!req.onlinePaymentAccepted() || !req.payAtSalonAccepted() || req.freeCancellationHours() != 0)
            throw new BusinessRuleException("Online token, salon balance and pre-start cancellation are fixed.");
        if (!java.util.Set.of(5,10,15,20,30,60).contains(req.slotMinutes())
                || req.lateGraceMinutes() < 10 || req.lateGraceMinutes() > 15)
            throw new BusinessRuleException("Invalid slot or grace period.");
        if (shop.getGraceMinutes() != req.lateGraceMinutes()) requireNoReservations(shopId);
        entityManager.createNativeQuery("""
                update shops set notice_minutes=:notice, advance_days=:days, grace_minutes=:grace,
                  slot_minutes=:step, cleanup_floor=:floor, allow_walk=:walk, allow_group=:groups,
                  booking_revision=booking_revision+1 where id=:id
                """).setParameter("notice",req.minAdvanceMinutes()).setParameter("days",req.maxAdvanceDays())
                .setParameter("grace",req.lateGraceMinutes()).setParameter("step",req.slotMinutes())
                .setParameter("floor",req.cleanupBufferMinutes()).setParameter("walk",req.walkInsAccepted())
                .setParameter("groups",req.groupBookingAccepted()).setParameter("id",shopId).executeUpdate();
        entityManager.refresh(shop);
        return ShopDtos.PolicyResponse.from(shop, null);
    }

    @Transactional
    public ShopDtos.OwnerShopResponse submitForApproval(Long ownerUserId, Long shopId) {
        Shop shop = requireOwnedShop(shopId, ownerUserId);
        ShopLifecyclePolicy.assertOwnerTransition(shop.getStatus(), ShopStatus.PENDING);

        if (addressRepository.findById(shopId).isEmpty()) {
            throw new BusinessRuleException("Complete salon address before submitting for approval.");
        }
        List<ShopBusinessHour> hours = businessHourRepository.findByShopIdOrderByDayOfWeekAsc(shopId);
        boolean hasOpenDay = hours.stream().anyMatch(h -> !h.isClosed() && !h.getIntervals().isEmpty());
        if (!hasOpenDay) {
            throw new BusinessRuleException(
                    "Configure at least one open business day before submitting for approval.");
        }

        ShopStatus prev = shop.getStatus();
        shop.transitionTo(ShopStatus.PENDING);
        shop = shopRepository.saveAndFlush(shop);

        statusHistoryRepository.save(new ShopStatusHistory(
                shopId, ownerUserId, prev, ShopStatus.PENDING, "Submitted for admin review", clock.instant()));
        return assembleOwnerResponse(shop);
    }

    @Transactional
    public ShopDtos.OwnerShopResponse pauseShop(Long ownerUserId, Long shopId) {
        Shop shop = requireOwnedShop(shopId, ownerUserId);
        ShopLifecyclePolicy.assertOwnerTransition(shop.getStatus(), ShopStatus.PAUSED);

        ShopStatus prev = shop.getStatus();
        shop.transitionTo(ShopStatus.PAUSED);
        shop = shopRepository.saveAndFlush(shop);

        statusHistoryRepository.save(new ShopStatusHistory(
                shopId, ownerUserId, prev, ShopStatus.PAUSED, "Paused by owner", clock.instant()));
        return assembleOwnerResponse(shop);
    }

    @Transactional
    public ShopDtos.OwnerShopResponse resumeShop(Long ownerUserId, Long shopId) {
        Shop shop = requireOwnedShop(shopId, ownerUserId);
        ShopLifecyclePolicy.assertOwnerTransition(shop.getStatus(), ShopStatus.ACTIVE);

        ShopStatus prev = shop.getStatus();
        shop.transitionTo(ShopStatus.ACTIVE);
        shop = shopRepository.saveAndFlush(shop);

        statusHistoryRepository.save(new ShopStatusHistory(
                shopId, ownerUserId, prev, ShopStatus.ACTIVE, "Resumed by owner", clock.instant()));
        return assembleOwnerResponse(shop);
    }

    @Transactional
    public ShopDtos.OwnerShopResponse archiveShop(Long ownerUserId, Long shopId, String reason) {
        Shop shop = requireOwnedShop(shopId, ownerUserId);
        lockCalendar(shopId);
        requireNoReservations(shopId);
        ShopLifecyclePolicy.assertOwnerTransition(shop.getStatus(), ShopStatus.ARCHIVED);

        ShopStatus prev = shop.getStatus();
        shop.transitionTo(ShopStatus.ARCHIVED);
        shop = shopRepository.saveAndFlush(shop);

        statusHistoryRepository.save(new ShopStatusHistory(
                shopId, ownerUserId, prev, ShopStatus.ARCHIVED,
                reason == null || reason.isBlank() ? "Archived by owner" : reason.trim(),
                clock.instant()));
        return assembleOwnerResponse(shop);
    }

    private ShopDtos.OwnerShopResponse insertDraftShop(
            Long ownerUserId,
            ShopDtos.CreateShopRequest req,
            String slug
    ) {
        Shop shop = new Shop(
                UUID.randomUUID(),
                ownerUserId,
                req.name().trim(),
                slug,
                req.description(),
                req.shopType(),
                req.contactEmail(),
                req.contactMobile(),
                req.websiteUrl(),
                req.businessRegNumber());
        Shop saved = shopRepository.saveAndFlush(shop);
        ShopPolicy policy = policyRepository.save(new ShopPolicy(saved.getId()));
        statusHistoryRepository.save(new ShopStatusHistory(
                saved.getId(), ownerUserId, null, ShopStatus.DRAFT, "Salon draft created", clock.instant()));
        return toOwnerResponse(saved, null, policy, List.of());
    }

    private Shop requireOwnedShop(Long shopId, Long ownerUserId) {
        return shopRepository.findByIdAndOwnerUserId(shopId, ownerUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Salon not found."));
    }

    private void lockCalendar(Long shopId) {
        shopRepository.findByIdForUpdate(shopId).orElseThrow(() -> new ResourceNotFoundException("Salon unavailable."));
    }

    private void requireNoReservations(Long shopId) {
        if (!entityManager.createNativeQuery("""
                select 1 from gg_visits where shop=:shop and released>clock_timestamp()
                and (state in ('CONFIRMED','CHECKED_IN','IN_PROGRESS')
                     or (state in ('PAY','REQUESTED') and deadline>clock_timestamp()))
                limit 1
                """).setParameter("shop", shopId).getResultList().isEmpty())
            throw new ConflictException("Resolve upcoming appointments before changing grace, timezone or archiving the salon.");
    }

    // Validate the resulting calendar, including removal of a special opening.
    private void validateCalendar(Long shopId) {
        entityManager.flush();
        var conflicts = entityManager.createNativeQuery("""
            with reserved as (
              select v.starts at time zone coalesce(a.timezone,'Asia/Kolkata') as local_start,
                     v.released at time zone coalesce(a.timezone,'Asia/Kolkata') as local_end, v.shop
              from gg_visits v left join shop_addresses a on a.shop_id=v.shop
              where v.shop=:shop and v.released>clock_timestamp()
              and (v.state in ('CONFIRMED','CHECKED_IN','IN_PROGRESS')
                   or (v.state in ('PAY','REQUESTED') and v.deadline>clock_timestamp()))
            )
            select 1 from reserved r left join shop_holidays h on h.shop_id=r.shop
              and cast(local_start as date) between h.start_date and h.end_date
            where case when h.shop_id is not null then
                h.closed or cast(local_start as time)<h.special_open_time or cast(local_end as time)>h.special_close_time
              else not exists(select from shop_business_hours b join shop_business_intervals i on i.business_hour_id=b.id
                where b.shop_id=r.shop and not b.closed and b.day_of_week=extract(isodow from local_start)
                and i.start_time<=cast(local_start as time) and i.end_time>=cast(local_end as time)) end
            limit 1
            """).setParameter("shop", shopId).getResultList();
        if (!conflicts.isEmpty()) throw new ConflictException(
                "Reschedule or cancel affected appointments before changing opening hours.");
    }

    private void checkHolidayRevision(ShopHoliday holiday, java.time.Instant revision) {
        if (revision == null || !revision.equals(holiday.getUpdatedAt()))
            throw new BusinessRuleException("Holiday changed. Reload before editing.");
    }

    private void validateHolidayRequest(ShopDtos.HolidayRequest req, Long shopId, UUID excludeId) {
        if (req.startDate().isAfter(req.endDate())) {
            throw new BusinessRuleException("Holiday startDate must be on or before endDate.");
        }
        if (!req.closed()) {
            if (req.specialOpenTime() == null || req.specialCloseTime() == null
                    || !req.specialOpenTime().isBefore(req.specialCloseTime())) {
                throw new BusinessRuleException(
                        "Special opening hours require specialOpenTime strictly before specialCloseTime.");
            }
        }
        if (holidayRepository.existsOverlappingHoliday(shopId, excludeId, req.startDate(), req.endDate())) {
            throw new ConflictException("Holiday override overlaps with an existing override.");
        }
    }

    private ShopDtos.OwnerShopResponse assembleOwnerResponse(Shop shop) {
        ShopAddress address = addressRepository.findById(shop.getId()).orElse(null);
        ShopPolicy policy = policyRepository.findById(shop.getId()).orElse(null);
        List<ShopDtos.AmenityResponse> amenities = shopAmenityRepository
                .findActiveAmenitiesForShop(shop.getId()).stream()
                .map(ShopDtos.AmenityResponse::from)
                .toList();
        return toOwnerResponse(shop, address, policy, amenities);
    }

    private static ShopDtos.OwnerShopResponse toOwnerResponse(
            Shop s,
            ShopAddress a,
            ShopPolicy p,
            List<ShopDtos.AmenityResponse> amenities
    ) {
        return new ShopDtos.OwnerShopResponse(
                s.getId(), s.getPublicId(), s.getName(), s.getSlug(), s.getDescription(),
                s.getShopType(), s.getContactEmail(), s.getContactMobile(),
                s.getWebsiteUrl(), s.getBusinessRegNumber(), s.getStatus(),
                s.getLatestRejectionReason(), s.getVerifiedAt(), s.getVersion(),
                s.getCreatedAt(), s.getUpdatedAt(),
                ShopDtos.AddressResponse.from(a),
                ShopDtos.PolicyResponse.from(s, p),
                amenities);
    }
}
