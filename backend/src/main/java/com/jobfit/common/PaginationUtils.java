package com.jobfit.common;

import com.jobfit.common.exception.BadRequestException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/**
 * Shared pagination and multi-column sorting utilities enforcing allowed page sizes
 * ({@code 10, 20, 50, 100}) and allow-listed sort properties.
 */
public final class PaginationUtils {

    public static final Set<Integer> ALLOWED_PAGE_SIZES = Set.of(10, 20, 50, 100);

    private PaginationUtils() {
    }

    /**
     * Builds a validated {@link Pageable} with configurable page size ({@code 10, 20, 50, 100})
     * and allow-listed multi-column sorting (e.g. {@code sort=createdAt,desc&sort=email,asc}).
     *
     * @param page              zero-based page index
     * @param size              page size (must be 10, 20, 50, or 100)
     * @param sortParams        raw sort directives ({@code field,direction})
     * @param allowedSortFields whitelist of valid JPA entity field names
     * @param defaultSort       fallback sort when {@code sortParams} is null or empty
     * @return validated {@link Pageable}
     */
    public static Pageable buildPageable(
            int page,
            int size,
            List<String> sortParams,
            Set<String> allowedSortFields,
            Sort defaultSort
    ) {
        if (page < 0) {
            throw new BadRequestException("INVALID_PAGE", "Page index must be 0 or greater.");
        }
        if (!ALLOWED_PAGE_SIZES.contains(size)) {
            throw new BadRequestException(
                    "INVALID_PAGE_SIZE",
                    "Page size must be one of: 10, 20, 50, 100."
            );
        }
        Sort sort = parseSort(sortParams, allowedSortFields, defaultSort);
        return PageRequest.of(page, size, sort);
    }

    /**
     * Parses one or more {@code field,direction} sort parameters against an explicit field whitelist.
     */
    public static Sort parseSort(List<String> sortParams, Set<String> allowedSortFields, Sort defaultSort) {
        if (sortParams == null || sortParams.isEmpty()) {
            return defaultSort;
        }
        List<Sort.Order> orders = new ArrayList<>();
        // Spring MVC splits a single "sort=field,desc" param into ["field", "desc"] when bound as List<String>.
        if (sortParams.size() == 2
                && !sortParams.get(0).contains(",")
                && isDirectionToken(sortParams.get(1))) {
            orders.add(createOrder(sortParams.get(0), sortParams.get(1), allowedSortFields));
            return Sort.by(orders);
        }

        for (String param : sortParams) {
            if (param == null || param.isBlank()) {
                continue;
            }
            String[] parts = param.split(",");
            String field = parts[0].trim();
            String direction = parts.length > 1 ? parts[1].trim() : "desc";
            orders.add(createOrder(field, direction, allowedSortFields));
        }

        return orders.isEmpty() ? defaultSort : Sort.by(orders);
    }

    private static boolean isDirectionToken(String value) {
        return "asc".equalsIgnoreCase(value.trim()) || "desc".equalsIgnoreCase(value.trim());
    }

    private static Sort.Order createOrder(String field, String direction, Set<String> allowedSortFields) {
        if (!allowedSortFields.contains(field)) {
            throw new BadRequestException(
                    "INVALID_SORT_FIELD",
                    "Unsupported sort field '" + field + "'. Allowed fields: " + allowedSortFields
            );
        }
        Sort.Direction dir;
        if ("asc".equalsIgnoreCase(direction)) {
            dir = Sort.Direction.ASC;
        } else if ("desc".equalsIgnoreCase(direction)) {
            dir = Sort.Direction.DESC;
        } else {
            throw new BadRequestException(
                    "INVALID_SORT_DIRECTION",
                    "Sort direction must be 'asc' or 'desc'."
            );
        }
        return new Sort.Order(dir, field);
    }
}
