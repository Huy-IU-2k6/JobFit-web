package com.jobfit.job.dto;

import com.jobfit.job.JobSkill;
import com.jobfit.job.RequirementType;
import com.jobfit.skill.SkillCategory;

/**
 * Response DTO representing a weighted skill attached to a job posting.
 */
public record JobSkillResponse(
        Long skillId,
        String skillName,
        SkillCategory category,
        RequirementType requirementType,
        int weight
) {
    /**
     * Maps a persisted {@link JobSkill} join entity to a {@link JobSkillResponse}.
     */
    public static JobSkillResponse from(JobSkill jobSkill) {
        return new JobSkillResponse(
                jobSkill.getSkill().getId(),
                jobSkill.getSkill().getName(),
                jobSkill.getSkill().getCategory(),
                jobSkill.getRequirementType(),
                jobSkill.getWeight()
        );
    }
}
