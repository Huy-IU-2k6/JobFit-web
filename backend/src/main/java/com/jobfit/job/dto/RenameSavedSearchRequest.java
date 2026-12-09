package com.jobfit.job.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request payload for renaming an existing saved search preset.
 */
public record RenameSavedSearchRequest(
        @NotBlank(message = "Search preset name is required.")
        @Size(max = 120, message = "Search preset name must be at most 120 characters.")
        String name
) {
}
