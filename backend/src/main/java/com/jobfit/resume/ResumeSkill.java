package com.jobfit.resume;

import com.jobfit.skill.Skill;
import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * N-N junction between {@link Resume} and {@link Skill} with proficiency (1..5) and years used (&gt;= 0).
 */
@Entity
@Table(name = "resume_skills")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ResumeSkill {

    @EmbeddedId
    private ResumeSkillId id;

    @MapsId("resumeId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "resume_id")
    private Resume resume;

    @MapsId("skillId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "skill_id")
    private Skill skill;

    @Column(name = "proficiency_level", nullable = false)
    @Builder.Default
    private int proficiencyLevel = 3;

    @Column(name = "years_used", nullable = false, precision = 4, scale = 1)
    @Builder.Default
    private BigDecimal yearsUsed = BigDecimal.ZERO;
}
