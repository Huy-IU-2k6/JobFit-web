package com.jobfit.job.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Request payload for creating or updating a job posting with optional weighted skill requirements.
 */
public record JobUpsertRequest(
        @NotNull(message = "Company ID is required.")
        Long companyId,

        @NotBlank(message = "Job title is required.")
        @Size(max = 200, message = "Job title must be at most 200 characters.")
        String title,

        @Size(max = 255, message = "Slug must be at most 255 characters.")
        String slug,

        @NotBlank(message = "Job description is required.")
        @Size(max = 20000, message = "Job description must be at most 20000 characters.")
        String description,

        @Pattern(
                regexp = "FULL_TIME|PART_TIME|CONTRACT|INTERNSHIP",
                message = "Job type must be FULL_TIME, PART_TIME, CONTRACT, or INTERNSHIP."
        )
        String jobType,

        @Pattern(
                regexp = "ONSITE|HYBRID|REMOTE",
                message = "Work mode must be ONSITE, HYBRID, or REMOTE."
        )
        String workMode,

        @NotNull(message = "Minimum salary is required.")
        @DecimalMin(value = "0.0", message = "Minimum salary must be >= 0.")
        BigDecimal salaryMin,

        @NotNull(message = "Maximum salary is required.")
        @DecimalMin(value = "0.0", message = "Maximum salary must be >= 0.")
        BigDecimal salaryMax,

        @Min(value = 0, message = "Minimum experience years must be >= 0.")
        Integer minExperienceYears,

        @NotBlank(message = "Location is required.")
        @Size(max = 150, message = "Location must be at most 150 characters.")
        String location,

        @NotNull(message = "Application deadline is required.")
        LocalDate deadline,

        List<@Valid JobSkillRequest> skills
) {
}
