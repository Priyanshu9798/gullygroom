package com.gullygroom.shop;

import com.gullygroom.common.api.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Public Salons", description = "Public active-salon catalogue")
public class PublicShopController {

    private final ShopPublicService publicService;

    public PublicShopController(ShopPublicService publicService) {
        this.publicService = publicService;
    }

    @GetMapping("/shops")
    @Operation(summary = "Search and paginate publicly active salons")
    public PageResponse<ShopDtos.PublicShopSummaryResponse> list(
            @RequestParam(required = false) String city,
            @RequestParam(required = false) String locality,
            @RequestParam(required = false) ShopType shopType,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String serviceQ,
            @RequestParam(required = false) String serviceCategory,
            @RequestParam(required = false) Long minPricePaise,
            @RequestParam(required = false) Long maxPricePaise,
            @RequestParam(required = false) String priceSort,
            @RequestParam(defaultValue = "false") boolean openNow,
            @RequestParam(required = false) String amenity,
            @RequestParam(defaultValue = "0") int minimumRating,
            @RequestParam(defaultValue = "false") boolean topRated,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return publicService.listPublicShops(city, locality, shopType, q, amenity, minimumRating, topRated, page, size,
                serviceQ, serviceCategory, minPricePaise, maxPricePaise, priceSort, openNow);
    }

    @GetMapping("/shops/{slug}")
    @Operation(summary = "Get a public salon by slug")
    public ShopDtos.PublicShopDetailResponse detail(@PathVariable String slug) {
        return publicService.getPublicShopBySlug(slug);
    }

    @GetMapping("/amenities")
    @Operation(summary = "List active amenities in the public catalogue")
    public List<ShopDtos.AmenityResponse> amenities() {
        return publicService.listPublicAmenities();
    }
}
