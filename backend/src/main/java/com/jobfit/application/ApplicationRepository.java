package com.jobfit.application;

import java.util.Collection;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Spring Data JPA repository for {@link Application} entities. List queries use {@code @EntityGraph}
 * to fetch job, company, seeker, and resume in one SQL statement (N+1 mitigation).
 */
@Repository
public interface ApplicationRepository extends JpaRepository<Application, Long> {

    boolean existsByJobIdAndSeekerId(Long jobId, Long seekerId);

    boolean existsByResumeIdAndStatusIn(Long resumeId, Collection<ApplicationStatus> statuses);

    @EntityGraph(attributePaths = {"job", "job.company", "seeker", "resume", "resume.skills", "resume.skills.skill"})
    @Query("SELECT a FROM Application a WHERE a.id = :id")
    Optional<Application> findDetailedById(@Param("id") Long id);

    @EntityGraph(attributePaths = {"job", "job.company", "seeker", "resume"})
    @Query("SELECT a FROM Application a WHERE a.seeker.id = :seekerId "
            + "AND (:status IS NULL OR a.status = :status)")
    Page<Application> findBySeeker(
            @Param("seekerId") Long seekerId,
            @Param("status") ApplicationStatus status,
            Pageable pageable
    );

    /**
     * Applicant pipeline for one job, served by {@code idx_app_ranking (job_id, status, match_score DESC)}.
     */
    @EntityGraph(attributePaths = {"job", "job.company", "seeker", "resume"})
    @Query("SELECT a FROM Application a WHERE a.job.id = :jobId "
            + "AND (:status IS NULL OR a.status = :status)")
    Page<Application> findByJob(
            @Param("jobId") Long jobId,
            @Param("status") ApplicationStatus status,
            Pageable pageable
    );

    /**
     * Applicant pipeline across every job of an employer's companies.
     */
    @EntityGraph(attributePaths = {"job", "job.company", "seeker", "resume"})
    @Query("SELECT a FROM Application a WHERE a.job.company.employerId = :employerId "
            + "AND (:status IS NULL OR a.status = :status)")
    Page<Application> findByEmployer(
            @Param("employerId") Long employerId,
            @Param("status") ApplicationStatus status,
            Pageable pageable
    );

    /**
     * Whether an employer may view a resume because it was submitted to one of their jobs.
     */
    @Query("SELECT COUNT(a) > 0 FROM Application a WHERE a.resume.id = :resumeId "
            + "AND a.job.company.employerId = :employerId")
    boolean existsByResumeIdAndEmployerId(@Param("resumeId") Long resumeId, @Param("employerId") Long employerId);

    /**
     * Returns IDs of all jobs the candidate has already applied to (used to exclude them from recommendations).
     */
    @Query("SELECT a.job.id FROM Application a WHERE a.seeker.id = :seekerId")
    Set<Long> findAppliedJobIdsBySeekerId(@Param("seekerId") Long seekerId);
}
