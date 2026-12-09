package com.jobfit.company.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * Request payload for Staff/Admin company verification moderation.
 */
public record CompanyVerifyRequest(
        @NotBlank(message = "Verification status is required.")
        @Pattern(
                regexp = "PENDING|VERIFIED|REJECTED",
                message = "Status must be PENDING, VERIFIED, or REJECTED."
        )
        String status
) {
}
