package com.jobfit.application.dto;

import com.jobfit.application.ApplicationStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Employer request to move an application to a new workflow state.
 */
public record StatusUpdateRequest(
        @NotNull(message = "Target status is required.")
        ApplicationStatus status,

        @Size(max = 2000, message = "Note must be at most 2000 characters.")
        String note
) {
}
