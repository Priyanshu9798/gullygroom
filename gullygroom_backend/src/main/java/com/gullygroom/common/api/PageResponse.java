package com.gullygroom.common.api;

import java.util.List;
import org.springframework.data.domain.Page;

/**
 * Standard paginated REST response envelope aligned with frontend discovery expectations.
 */
public record PageResponse<T>(
        List<T> items,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean hasNext
) {
    public static <T> PageResponse<T> from(Page<T> springPage) {
        return new PageResponse<>(
                springPage.getContent(),
                springPage.getNumber(),
                springPage.getSize(),
                springPage.getTotalElements(),
                springPage.getTotalPages(),
                springPage.hasNext());
    }
}
