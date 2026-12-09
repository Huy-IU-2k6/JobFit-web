package com.jobfit.job.dto;

import jakarta.validation.constraints.Size;

/**
 * Optional request body when bookmarking a job posting.
 */
public record SaveJobRequest(
        @Size(max = 500, message = "Note must be at most 500 characters.")
        String note
) {
}
