package com.jobfit.resume.dto;

import com.jobfit.resume.ResumeSkill;
import com.jobfit.skill.SkillCategory;
import java.math.BigDecimal;

/**
 * Skill declared on a resume with proficiency (1..5) and years used.
 */
public record ResumeSkillResponse(
        Long skillId,
        String name,
        SkillCategory category,
        int proficiencyLevel,
        BigDecimal yearsUsed
) {

    public static ResumeSkillResponse from(ResumeSkill resumeSkill) {
        return new ResumeSkillResponse(
                resumeSkill.getSkill().getId(),
                resumeSkill.getSkill().getName(),
                resumeSkill.getSkill().getCategory(),
                resumeSkill.getProficiencyLevel(),
                resumeSkill.getYearsUsed()
        );
    }
}
