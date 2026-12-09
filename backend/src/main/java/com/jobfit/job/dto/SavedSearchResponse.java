package com.jobfit.job.dto;

import com.jobfit.job.SavedSearch;
import java.time.LocalDateTime;

/**
 * Response DTO representing a candidate's saved search filter preset.
 */
public record SavedSearchResponse(
        Long id,
        Long userId,
        String name,
        String criteriaJson,
        LocalDateTime createdAt
) {
    public static SavedSearchResponse from(SavedSearch savedSearch) {
        return new SavedSearchResponse(
                savedSearch.getId(),
                savedSearch.getUserId(),
                savedSearch.getName(),
                savedSearch.getCriteriaJson(),
                savedSearch.getCreatedAt()
        );
    }
}
