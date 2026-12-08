package com.jobfit.application.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Request body for applying to a job with one of the seeker's resumes.
 */
public record ApplyRequest(
        @NotNull(message = "Job is required.")
        Long jobId,

        @NotNull(message = "Please choose a resume.")
        Long resumeId,

        @Size(max = 5000, message = "Cover letter must be at most 5000 characters.")
        String coverLetter
) {
}
