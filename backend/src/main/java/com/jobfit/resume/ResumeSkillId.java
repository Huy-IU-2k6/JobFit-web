package com.jobfit.resume;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Composite primary key ({@code resume_id}, {@code skill_id}) of the {@code resume_skills} junction table.
 */
@Embeddable
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class ResumeSkillId implements Serializable {

    @Column(name = "resume_id")
    private Long resumeId;

    @Column(name = "skill_id")
    private Long skillId;
}
