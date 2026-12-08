package com.jobfit.job;

import com.jobfit.common.BaseAuditEntity;
import com.jobfit.company.Company;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * JPA entity mapped to the {@code jobs} table (job postings with moderation status and soft delete).
 */
@Entity
@Table(name = "jobs")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Job extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "slug", nullable = false, unique = true, length = 255)
    private String slug;

    @Column(name = "description", nullable = false, columnDefinition = "TEXT")
    private String description;

    @Column(name = "job_type", nullable = false, length = 20)
    @Builder.Default
    private String jobType = "FULL_TIME";

    @Column(name = "work_mode", nullable = false, length = 20)
    @Builder.Default
    private String workMode = "HYBRID";

    @Column(name = "salary_min", nullable = false, precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal salaryMin = BigDecimal.ZERO;

    @Column(name = "salary_max", nullable = false, precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal salaryMax = BigDecimal.ZERO;

    @Column(name = "min_experience_years", nullable = false)
    @Builder.Default
    private int minExperienceYears = 0;

    @Column(name = "location", nullable = false, length = 150)
    private String location;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    @Builder.Default
    private JobStatus status = JobStatus.DRAFT;

    @Column(name = "deadline", nullable = false)
    private LocalDate deadline;

    @Column(name = "is_deleted", nullable = false)
    @Builder.Default
    private boolean deleted = false;

    @OneToMany(mappedBy = "job", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<JobSkill> skills = new ArrayList<>();

    /**
     * Returns the employer user ID that owns this job through its company (used for anti-IDOR checks).
     */
    public Long getEmployerId() {
        return company == null ? null : company.getEmployerId();
    }
}
