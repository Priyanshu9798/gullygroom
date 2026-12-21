package com.gullygroom.shop;

import com.gullygroom.common.api.PageResponse;
import com.gullygroom.common.exception.ResourceNotFoundException;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Public salon catalogue service returning only {@link ShopStatus#ACTIVE} salons
 * with non-sensitive DTOs.
 */
@Service
public class ShopPublicService {

    private static final int MAX_PAGE_SIZE = 50;

    private final com.gullygroom.operations.MediaLibrary media;
    private final ShopRepository shopRepository;
    private final ShopAddressRepository addressRepository;
    private final ShopBusinessHourRepository businessHourRepository;
    private final ShopAmenityRepository shopAmenityRepository;
    private final ShopPolicyRepository policyRepository;
    private final AmenityRepository amenityRepository;

    private final RatedDiscovery discovery;
    public ShopPublicService(
            RatedDiscovery discovery,
            com.gullygroom.operations.MediaLibrary media,
            ShopRepository shopRepository,
            ShopAddressRepository addressRepository,
            ShopBusinessHourRepository businessHourRepository,
            ShopAmenityRepository shopAmenityRepository,
            ShopPolicyRepository policyRepository,
            AmenityRepository amenityRepository
    ) {
        this.discovery = discovery;
        this.media = media;
        this.shopRepository = shopRepository;
        this.addressRepository = addressRepository;
        this.businessHourRepository = businessHourRepository;
        this.shopAmenityRepository = shopAmenityRepository;
        this.policyRepository = policyRepository;
        this.amenityRepository = amenityRepository;
    }

    @Transactional(readOnly = true, isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public PageResponse<ShopDtos.PublicShopSummaryResponse> listPublicShops(
            String city,
            String locality,
            ShopType shopType,
            String q,
            String amenityCode,
            int minimumRating, boolean topRated, int page,
            int size
    ) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), MAX_PAGE_SIZE);
        PageRequest pageable = PageRequest.of(
                safePage, safeSize, Sort.by(Sort.Direction.ASC, "name").and(Sort.by("id")));

        if(minimumRating<0 || minimumRating>5)
            throw new com.gullygroom.common.exception.BusinessRuleException("Minimum rating must be between 0 and 5.");
        Page<Shop> result = topRated || minimumRating>0
            ? discovery.page(blankToNull(city),blankToNull(locality),shopType,blankToNull(q),blankToNull(amenityCode),
                minimumRating,topRated,pageable)
            : shopRepository.searchPublicShops(
                blankToNull(city),
                blankToNull(locality),
                shopType,
                blankToNull(q),
                blankToNull(amenityCode),
                pageable);

        List<Long> shopIds = result.getContent().stream().map(Shop::getId).toList();
        if (shopIds.isEmpty()) {
            return PageResponse.from(result.map(s -> null));
        }

        Map<Long, ShopAddress> addresses = addressRepository.findByShopIdIn(shopIds).stream()
                .collect(Collectors.toMap(ShopAddress::getShopId, a -> a));

        Map<Long, List<ShopDtos.AmenityResponse>> amenitiesByShop = shopAmenityRepository
                .findActiveAmenitiesForShops(shopIds).stream()
                .collect(Collectors.groupingBy(
                        row -> (Long) row[0],
                        Collectors.mapping(
                                row -> ShopDtos.AmenityResponse.from((Amenity) row[1]),
                                Collectors.toList())));

        var scores = discovery.scores(shopIds);
        var covers = media.covers(shopIds);
        Page<ShopDtos.PublicShopSummaryResponse> mapped = result.map(s -> {
            ShopAddress a = addresses.get(s.getId());
            return new ShopDtos.PublicShopSummaryResponse(
                    s.getPublicId(),
                    s.getSlug(),
                    s.getName(),
                    s.getDescription(),
                    s.getShopType(),
                    a != null ? a.getLocality() : null,
                    a != null ? a.getCity() : null,
                    a != null ? a.getLatitude() : null,
                    a != null ? a.getLongitude() : null,
                    amenitiesByShop.getOrDefault(s.getId(), List.of()), covers.get(s.getId()), scores.getOrDefault(s.getId(),Map.of("votes",0)));
        });
        return PageResponse.from(mapped);
    }

    @Transactional(readOnly = true)
    public ShopDtos.PublicShopDetailResponse getPublicShopBySlug(String slug) {
        Shop shop = shopRepository.findBySlugAndStatus(slug, ShopStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Salon not found."));

        ShopAddress address = addressRepository.findById(shop.getId()).orElse(null);
        ShopPolicy policy = policyRepository.findById(shop.getId()).orElse(null);
        List<ShopDtos.AmenityResponse> amenities = shopAmenityRepository
                .findActiveAmenitiesForShop(shop.getId()).stream()
                .map(ShopDtos.AmenityResponse::from)
                .toList();
        List<ShopDtos.DayBusinessHoursDto> hours = businessHourRepository
                .findByShopIdOrderByDayOfWeekAsc(shop.getId()).stream()
                .map(h -> new ShopDtos.DayBusinessHoursDto(
                        h.getDayOfWeek(),
                        h.isClosed(),
                        h.getIntervals().stream()
                                .map(i -> new ShopDtos.BusinessIntervalDto(i.getStartTime(), i.getEndTime()))
                                .toList()))
                .toList();

        return new ShopDtos.PublicShopDetailResponse(
                shop.getPublicId(),
                shop.getSlug(),
                shop.getName(),
                shop.getDescription(),
                shop.getShopType(),
                shop.getContactEmail(),
                shop.getContactMobile(),
                shop.getWebsiteUrl(),
                ShopDtos.AddressResponse.from(address),
                amenities,
                hours,
                ShopDtos.PolicyResponse.from(shop, null),
                media.covers(List.of(shop.getId())).getOrDefault(shop.getId(),Map.of()));
    }

    @Transactional(readOnly = true)
    public List<ShopDtos.AmenityResponse> listPublicAmenities() {
        return amenityRepository.findByActiveTrueOrderByNameAsc().stream()
                .map(ShopDtos.AmenityResponse::from)
                .toList();
    }

    private static String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }
}
