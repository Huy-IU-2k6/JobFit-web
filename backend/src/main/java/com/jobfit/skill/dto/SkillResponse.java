package com.jobfit.skill.dto;

import com.jobfit.skill.Skill;
import com.jobfit.skill.SkillCategory;
import java.time.LocalDateTime;

/**
 * Response DTO representing a normalized skill taxonomy item.
 */
public record SkillResponse(
        Long id,
        String name,
        SkillCategory category,
        String description,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    /**
     * Maps a persisted {@link Skill} entity to a {@link SkillResponse}.
     */
    public static SkillResponse from(Skill skill) {
        return new SkillResponse(
                skill.getId(),
                skill.getName(),
                skill.getCategory(),
                skill.getDescription(),
                skill.getCreatedAt(),
                skill.getUpdatedAt()
        );
    }
}
