package com.jobfit.resume;

import com.jobfit.common.BaseAuditEntity;
import com.jobfit.skill.Skill;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Candidate resume (CV) mapped to the {@code resumes} table: PDF file reference, PDFBox-extracted text,
 * declared skills, default flag, and soft delete.
 */
@Entity
@Table(name = "resumes")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Resume extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "seeker_id", nullable = false)
    private Long seekerId;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "summary", columnDefinition = "TEXT")
    private String summary;

    @Column(name = "years_of_experience", nullable = false)
    @Builder.Default
    private int yearsOfExperience = 0;

    @Column(name = "expected_salary", precision = 12, scale = 2)
    private BigDecimal expectedSalary;

    @Column(name = "file_name", length = 255)
    private String fileName;

    @Column(name = "file_url", length = 500)
    private String fileUrl;

    @Column(name = "parsed_text", columnDefinition = "LONGTEXT")
    private String parsedText;

    @Column(name = "is_default", nullable = false)
    @Builder.Default
    private boolean defaultResume = false;

    @Column(name = "is_deleted", nullable = false)
    @Builder.Default
    private boolean deleted = false;

    @OneToMany(mappedBy = "resume", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<ResumeSkill> skills = new ArrayList<>();

    /**
     * Returns the IDs of all skills declared on this resume.
     */
    public Set<Long> skillIds() {
        return skills.stream().map(rs -> rs.getSkill().getId()).collect(Collectors.toSet());
    }

    /**
     * Adds a skill if it is not already present.
     *
     * @return {@code true} when the skill was added
     */
    public boolean addSkill(Skill skill, int proficiencyLevel, BigDecimal yearsUsed) {
        boolean exists = skills.stream().anyMatch(rs -> rs.getSkill().getId().equals(skill.getId()));
        if (exists) {
            return false;
        }
        skills.add(ResumeSkill.builder()
                .id(new ResumeSkillId(id, skill.getId()))
                .resume(this)
                .skill(skill)
                .proficiencyLevel(proficiencyLevel)
                .yearsUsed(yearsUsed == null ? BigDecimal.ZERO : yearsUsed)
                .build());
        return true;
    }
}
