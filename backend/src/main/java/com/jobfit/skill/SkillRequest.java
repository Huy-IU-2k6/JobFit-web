package com.jobfit.skill.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record SkillRequest(
        @NotBlank(message = "Skill name is required")
        @Size(max = 100, message = "Skill name must be at most 100 characters")
        String name,

        @NotBlank(message = "Category is required")
        @Pattern(
                regexp = "BACKEND|FRONTEND|DATABASE|DEVOPS|DATA|MOBILE|QA|SOFT_SKILL",
                message = "Invalid skill category"
        )
        String category,

        @Size(max = 500, message = "Description must be at most 500 characters")
        String description
) {}
