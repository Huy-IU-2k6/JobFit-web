package com.jobfit.job.dto;

import com.jobfit.job.RequirementType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * Skill requirement item attached to a job creation or update request.
 */
public record JobSkillRequest(
        @NotNull(message = "Skill ID is required.")
        Long skillId,

        RequirementType requirementType,

        @Min(value = 1, message = "Weight must be between 1 and 5.")
        @Max(value = 5, message = "Weight must be between 1 and 5.")
        Integer weight
) {
}
