package com.jobfit.job.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request payload for creating a saved multi-criteria job search preset.
 */
public record SavedSearchRequest(
        @NotBlank(message = "Search preset name is required.")
        @Size(max = 120, message = "Search preset name must be at most 120 characters.")
        String name,

        @NotBlank(message = "Search criteria JSON is required.")
        String criteriaJson
) {
}
