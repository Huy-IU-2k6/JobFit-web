package com.jobfit.job.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Request payload for Staff/Admin moderation of a pending job posting.
 */
public record JobModerateRequest(
        @NotBlank(message = "Moderation action is required.")
        @Pattern(regexp = "APPROVE|REJECT", message = "Action must be APPROVE or REJECT.")
        String action,

        @Size(max = 500, message = "Rejection reason must be at most 500 characters.")
        String reason
) {
}
