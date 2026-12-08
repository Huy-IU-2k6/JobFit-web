package com.jobfit.resume.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

/**
 * Request body for editing resume metadata and replacing its skill list.
 */
public record ResumeUpdateRequest(
        @NotBlank(message = "Title is required.")
        @Size(max = 200, message = "Title must be at most 200 characters.")
        String title,

        @Size(max = 5000, message = "Summary must be at most 5000 characters.")
        String summary,

        @Min(value = 0, message = "Years of experience cannot be negative.")
        @Max(value = 60, message = "Years of experience must be 60 or less.")
        int yearsOfExperience,

        @DecimalMin(value = "0.0", message = "Expected salary cannot be negative.")
        @DecimalMax(value = "9999999999.99", message = "Expected salary is too large.")
        BigDecimal expectedSalary,

        @Size(max = 50, message = "A resume can list at most 50 skills.")
        List<@Valid ResumeSkillRequest> skills
) {
}
