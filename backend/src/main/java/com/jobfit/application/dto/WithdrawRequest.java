package com.jobfit.application.dto;

import jakarta.validation.constraints.Size;

/**
 * Optional reason supplied by a job seeker when withdrawing an application.
 */
public record WithdrawRequest(
        @Size(max = 1000, message = "Reason must be at most 1000 characters.")
        String reason
) {
}
