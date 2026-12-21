package com.couzydrezz.common.api;

import java.util.List;
import org.springframework.data.domain.Page;

/**
 * Paginated list envelope (Section 7.1): 1-based {@code page}, default page
 * size 20, maximum 100 enforced at the controller boundary.
 */
public record PageResponse<T>(
        List<T> items,
        int page,
        int pageSize,
        long totalItems,
        int totalPages) {

    public PageResponse {
        items = items == null ? List.of() : List.copyOf(items);
        if (page < 1) {
            throw new IllegalArgumentException("page must be 1-based and positive");
        }
        if (pageSize < 1) {
            throw new IllegalArgumentException("pageSize must be positive");
        }
        if (totalItems < 0) {
            throw new IllegalArgumentException("totalItems must not be negative");
        }
    }

    public static <T> PageResponse<T> of(List<T> items, int page, int pageSize, long totalItems) {
        if (pageSize < 1) {
            throw new IllegalArgumentException("pageSize must be positive");
        }
        int totalPages = (int) ((totalItems + pageSize - 1) / pageSize);
        return new PageResponse<>(items, page, pageSize, totalItems, totalPages);
    }

    /** Adapts a Spring Data {@code Page} (zero-based) to the public envelope. */
    public static <T> PageResponse<T> from(Page<T> source) {
        return new PageResponse<>(
                source.getContent(),
                source.getNumber() + 1,
                source.getSize(),
                source.getTotalElements(),
                source.getTotalPages());
    }
}
