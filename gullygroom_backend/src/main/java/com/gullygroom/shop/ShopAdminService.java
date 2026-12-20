package com.gullygroom.shop;

import com.gullygroom.common.api.PageResponse;
import com.gullygroom.common.exception.BusinessRuleException;
import com.gullygroom.common.exception.ConflictException;
import com.gullygroom.common.exception.ResourceNotFoundException;
import java.time.Clock;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Administrator-only salon verification, moderation, and amenity catalogue management.
 */
@Service
@PreAuthorize("hasRole('ADMIN')")
public class ShopAdminService {

    private final ShopRepository shopRepository;
    private final ShopAddressRepository addressRepository;
    private final ShopPolicyRepository policyRepository;
    private final ShopAmenityRepository shopAmenityRepository;
    private final ShopStatusHistoryRepository statusHistoryRepository;
    private final AmenityRepository amenityRepository;
    private final Clock clock;

    public ShopAdminService(
            ShopRepository shopRepository,
            ShopAddressRepository addressRepository,
            ShopPolicyRepository policyRepository,
            ShopAmenityRepository shopAmenityRepository,
            ShopStatusHistoryRepository statusHistoryRepository,
            AmenityRepository amenityRepository,
            Clock clock
    ) {
        this.shopRepository = shopRepository;
        this.addressRepository = addressRepository;
        this.policyRepository = policyRepository;
        this.shopAmenityRepository = shopAmenityRepository;
        this.statusHistoryRepository = statusHistoryRepository;
        this.amenityRepository = amenityRepository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PageResponse<ShopDtos.OwnerShopResponse> listShops(ShopStatus status, int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 50);
        PageRequest pageable = PageRequest.of(safePage, safeSize);

        Page<Shop> result = status != null
                ? shopRepository.findByStatusOrderByCreatedAtDesc(status, pageable)
                : shopRepository.findAll(pageable);

        return PageResponse.from(result.map(this::toAdminResponse));
    }

    @Transactional(readOnly = true)
    public ShopDtos.OwnerShopResponse getShop(Long shopId) {
        Shop shop = shopRepository.findById(shopId)
                .orElseThrow(() -> new ResourceNotFoundException("Salon not found."));
        return toAdminResponse(shop);
    }

    @Transactional
    public ShopDtos.OwnerShopResponse approveShop(Long adminUserId, Long shopId, String reason) {
        Shop shop = shopRepository.findByIdForUpdate(shopId)
                .orElseThrow(() -> new ResourceNotFoundException("Salon not found."));
        ShopLifecyclePolicy.assertAdminTransition(shop.getStatus(), ShopStatus.ACTIVE);

        ShopStatus prev = shop.getStatus();
        shop.markApproved(adminUserId, clock.instant());
        shop = shopRepository.saveAndFlush(shop);

        statusHistoryRepository.save(new ShopStatusHistory(
                shopId, adminUserId, prev, ShopStatus.ACTIVE, reason, clock.instant()));
        return toAdminResponse(shop);
    }

    @Transactional
    public ShopDtos.OwnerShopResponse rejectShop(Long adminUserId, Long shopId, String reason) {
        Shop shop = shopRepository.findByIdForUpdate(shopId)
                .orElseThrow(() -> new ResourceNotFoundException("Salon not found."));
        ShopLifecyclePolicy.assertAdminTransition(shop.getStatus(), ShopStatus.REJECTED);

        ShopStatus prev = shop.getStatus();
        shop.markRejected(reason.trim());
        shop = shopRepository.saveAndFlush(shop);

        statusHistoryRepository.save(new ShopStatusHistory(
                shopId, adminUserId, prev, ShopStatus.REJECTED, reason.trim(), clock.instant()));
        return toAdminResponse(shop);
    }

    @Transactional
    public ShopDtos.OwnerShopResponse suspendShop(Long adminUserId, Long shopId, String reason) {
        Shop shop = shopRepository.findByIdForUpdate(shopId)
                .orElseThrow(() -> new ResourceNotFoundException("Salon not found."));
        ShopLifecyclePolicy.assertAdminTransition(shop.getStatus(), ShopStatus.SUSPENDED);

        ShopStatus prev = shop.getStatus();
        shop.transitionTo(ShopStatus.SUSPENDED);
        shop = shopRepository.saveAndFlush(shop);

        statusHistoryRepository.save(new ShopStatusHistory(
                shopId, adminUserId, prev, ShopStatus.SUSPENDED, reason.trim(), clock.instant()));
        return toAdminResponse(shop);
    }

    @Transactional
    public ShopDtos.OwnerShopResponse restoreShop(
            Long adminUserId,
            Long shopId,
            ShopStatus restoreTo,
            String reason
    ) {
        ShopStatus target = restoreTo != null ? restoreTo : ShopStatus.ACTIVE;
        if (target != ShopStatus.ACTIVE && target != ShopStatus.PAUSED) {
            throw new BusinessRuleException("Suspended salon can only be restored to ACTIVE or PAUSED.");
        }
        Shop shop = shopRepository.findByIdForUpdate(shopId)
                .orElseThrow(() -> new ResourceNotFoundException("Salon not found."));
        ShopLifecyclePolicy.assertAdminTransition(shop.getStatus(), target);

        ShopStatus prev = shop.getStatus();
        shop.transitionTo(target);
        shop = shopRepository.saveAndFlush(shop);

        statusHistoryRepository.save(new ShopStatusHistory(
                shopId, adminUserId, prev, target, reason.trim(), clock.instant()));
        return toAdminResponse(shop);
    }

    @Transactional(readOnly = true)
    public List<ShopDtos.StatusHistoryResponse> getStatusHistory(Long shopId) {
        if (!shopRepository.existsById(shopId)) {
            throw new ResourceNotFoundException("Salon not found.");
        }
        return statusHistoryRepository.findByShopIdOrderByCreatedAtDesc(shopId).stream()
                .map(ShopDtos.StatusHistoryResponse::from)
                .toList();
    }

    @Transactional
    public ShopDtos.AmenityResponse createAmenity(ShopDtos.CreateAmenityRequest req) {
        String code = req.code().trim().toUpperCase();
        if (amenityRepository.findByCode(code).isPresent()) {
            throw new ConflictException("Amenity code already exists: " + code);
        }
        Amenity amenity = amenityRepository.save(new Amenity(code, req.name(), clock.instant()));
        return ShopDtos.AmenityResponse.from(amenity);
    }

    @Transactional
    public ShopDtos.AmenityResponse updateAmenity(Long amenityId, ShopDtos.UpdateAmenityRequest req) {
        Amenity amenity = amenityRepository.findById(amenityId)
                .orElseThrow(() -> new ResourceNotFoundException("Amenity not found."));
        amenity.update(req.name(), req.active());
        return ShopDtos.AmenityResponse.from(amenityRepository.save(amenity));
    }

    private ShopDtos.OwnerShopResponse toAdminResponse(Shop s) {
        ShopAddress a = addressRepository.findById(s.getId()).orElse(null);
        ShopPolicy p = policyRepository.findById(s.getId()).orElse(null);
        List<ShopDtos.AmenityResponse> amenities = shopAmenityRepository
                .findActiveAmenitiesForShop(s.getId()).stream()
                .map(ShopDtos.AmenityResponse::from)
                .toList();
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
