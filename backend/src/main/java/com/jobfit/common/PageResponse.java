package com.jobfit.common;

import java.util.List;
import lombok.Builder;
import lombok.Getter;
import org.springframework.data.domain.Page;

/**
 * Standardized pagination wrapper with 1-based display bounds ("Showing X-Y of Z results").
 *
 * @param <T> item DTO type
 */
@Getter
@Builder
public class PageResponse<T> {

    private final List<T> items;
    private final int page;
    private final int size;
    private final long totalElements;
    private final int totalPages;
    private final long from;
    private final long to;

    /**
     * Converts a Spring Data {@link Page} into a {@link PageResponse} with inclusive 1-based range indices.
     */
    public static <T> PageResponse<T> from(Page<T> springPage) {
        long total = springPage.getTotalElements();
        int count = springPage.getNumberOfElements();
        long fromIndex = count == 0 ? 0 : ((long) springPage.getNumber() * springPage.getSize()) + 1;
        long toIndex = count == 0 ? 0 : fromIndex + count - 1;

        return PageResponse.<T>builder()
                .items(springPage.getContent())
                .page(springPage.getNumber())
                .size(springPage.getSize())
                .totalElements(total)
                .totalPages(springPage.getTotalPages())
                .from(fromIndex)
                .to(toIndex)
                .build();
    }
}
