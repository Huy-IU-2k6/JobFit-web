package com.jobfit.resume.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

/**
 * One skill entry on a resume update request.
 */
public record ResumeSkillRequest(
        @NotNull(message = "Skill is required.")
        Long skillId,

        @Min(value = 1, message = "Proficiency must be between 1 and 5.")
        @Max(value = 5, message = "Proficiency must be between 1 and 5.")
        int proficiencyLevel,

        @DecimalMin(value = "0.0", message = "Years used cannot be negative.")
        @DecimalMax(value = "60.0", message = "Years used must be 60 or less.")
        BigDecimal yearsUsed
) {
}
