package com.jobfit.job;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Spring Data JPA repository for {@link Job} postings, including MySQL 8.0 FULLTEXT search,
 * moderation queues, recommendation lookups, and scheduled expiration.
 */
@Repository
public interface JobRepository extends JpaRepository<Job, Long> {

    /**
     * Loads a job with its company and weighted skill requirements in one query (avoids N+1 when scoring).
     */
    @EntityGraph(attributePaths = {"company", "skills", "skills.skill"})
    @Query("SELECT j FROM Job j WHERE j.id = :id")
    Optional<Job> findWithSkillsById(@Param("id") Long id);

    /**
     * Loads a non-deleted job with its company and weighted skills in one query.
     */
    @EntityGraph(attributePaths = {"company", "skills", "skills.skill"})
    @Query("SELECT j FROM Job j WHERE j.id = :id AND j.deleted = false")
    Optional<Job> findActiveDetailedById(@Param("id") Long id);

    /**
     * Batch-loads full job details (company + skills) for a page of job IDs in one query.
     */
    @EntityGraph(attributePaths = {"company", "skills", "skills.skill"})
    @Query("SELECT DISTINCT j FROM Job j WHERE j.id IN :ids")
    List<Job> findAllWithDetailsByIdIn(@Param("ids") Collection<Long> ids);

    /**
     * Lists all non-deleted jobs owned by an employer across their companies, newest first.
     */
    @EntityGraph(attributePaths = {"company", "skills", "skills.skill"})
    @Query("SELECT DISTINCT j FROM Job j WHERE j.deleted = false AND j.company.employerId = :employerId "
            + "ORDER BY j.createdAt DESC, j.id DESC")
    List<Job> findActiveByEmployerId(@Param("employerId") Long employerId);

    /**
     * Lists non-deleted jobs by moderation status (e.g. {@code PENDING} queue for Staff).
     */
    @EntityGraph(attributePaths = {"company", "skills", "skills.skill"})
    @Query("SELECT DISTINCT j FROM Job j WHERE j.deleted = false AND j.status = :status "
            + "ORDER BY j.createdAt DESC, j.id DESC")
    List<Job> findActiveByStatusOrderByCreatedAtDesc(@Param("status") JobStatus status);

    /**
     * Loads all active, non-expired OPEN jobs with skills for candidate match recommendations.
     */
    @EntityGraph(attributePaths = {"company", "skills", "skills.skill"})
    @Query("SELECT DISTINCT j FROM Job j WHERE j.deleted = false "
            + "AND j.status = com.jobfit.job.JobStatus.OPEN "
            + "AND j.deadline >= :today "
            + "ORDER BY j.createdAt DESC")
    List<Job> findOpenJobsForRecommendation(@Param("today") LocalDate today);

    boolean existsBySlug(String slug);

    boolean existsBySlugAndIdNot(String slug, Long id);

    /**
     * Detects semantic duplicates (same company, title, and location) across active jobs so
     * external career boards that publish multiple posting IDs for the same role are not duplicated.
     */
    @Query("SELECT CASE WHEN COUNT(j) > 0 THEN true ELSE false END FROM Job j "
            + "WHERE j.deleted = false "
            + "AND LOWER(j.title) = LOWER(:title) "
            + "AND LOWER(j.company.name) = LOWER(:companyName) "
            + "AND LOWER(j.location) = LOWER(:location)")
    boolean existsActiveByTitleCompanyAndLocation(
            @Param("title") String title,
            @Param("companyName") String companyName,
            @Param("location") String location
    );

    /**
     * Loads active jobs synced from external career portals so newly added taxonomy skills
     * can be linked and duplicate external postings deduplicated automatically on startup.
     */
    @EntityGraph(attributePaths = {"company", "skills", "skills.skill"})
    @Query("SELECT DISTINCT j FROM Job j WHERE j.deleted = false AND ("
            + "j.slug LIKE 'sr-%' OR j.slug LIKE 'gh-%' OR j.slug LIKE 'ashby-%' "
            + "OR j.slug LIKE 'an-%' OR j.slug LIKE 'remotive-%') "
            + "ORDER BY j.id ASC")
    List<Job> findAllActiveExternalJobs();

    /**
     * Public Job Board search powered by MySQL 8.0 {@code FULLTEXT INDEX idx_jobs_fulltext}
     * with 6 optional criteria filters. Returns paginated IDs so callers can batch-fetch
     * {@code company} and {@code skills} via {@link #findAllWithDetailsByIdIn} without N+1 queries.
     */
    @Query(
            value = "SELECT j.id FROM jobs j "
                    + "WHERE j.is_deleted = 0 "
                    + "AND j.status = 'OPEN' "
                    + "AND j.deadline >= :today "
                    + "AND (:rawKeyword IS NULL OR ("
                    + "    (:booleanQuery IS NOT NULL AND MATCH(j.title, j.description) AGAINST (:booleanQuery IN BOOLEAN MODE)) "
                    + "    OR LOWER(j.title) LIKE LOWER(CONCAT('%', :rawKeyword, '%')) "
                    + "    OR LOWER(j.description) LIKE LOWER(CONCAT('%', :rawKeyword, '%'))"
                    + ")) "
                    + "AND (:workMode IS NULL OR j.work_mode = :workMode) "
                    + "AND (:jobType IS NULL OR j.job_type = :jobType) "
                    + "AND (:location IS NULL OR LOWER(j.location) LIKE LOWER(CONCAT('%', :location, '%'))) "
                    + "AND (:minSalary IS NULL OR j.salary_max >= :minSalary) "
                    + "AND (:maxExp IS NULL OR j.min_experience_years <= :maxExp) "
                    + "AND (:skillId IS NULL OR EXISTS ("
                    + "    SELECT 1 FROM job_skills js WHERE js.job_id = j.id AND js.skill_id = :skillId"
                    + "))",
            countQuery = "SELECT COUNT(j.id) FROM jobs j "
                    + "WHERE j.is_deleted = 0 "
                    + "AND j.status = 'OPEN' "
                    + "AND j.deadline >= :today "
                    + "AND (:rawKeyword IS NULL OR ("
                    + "    (:booleanQuery IS NOT NULL AND MATCH(j.title, j.description) AGAINST (:booleanQuery IN BOOLEAN MODE)) "
                    + "    OR LOWER(j.title) LIKE LOWER(CONCAT('%', :rawKeyword, '%')) "
                    + "    OR LOWER(j.description) LIKE LOWER(CONCAT('%', :rawKeyword, '%'))"
                    + ")) "
                    + "AND (:workMode IS NULL OR j.work_mode = :workMode) "
                    + "AND (:jobType IS NULL OR j.job_type = :jobType) "
                    + "AND (:location IS NULL OR LOWER(j.location) LIKE LOWER(CONCAT('%', :location, '%'))) "
                    + "AND (:minSalary IS NULL OR j.salary_max >= :minSalary) "
                    + "AND (:maxExp IS NULL OR j.min_experience_years <= :maxExp) "
                    + "AND (:skillId IS NULL OR EXISTS ("
                    + "    SELECT 1 FROM job_skills js WHERE js.job_id = j.id AND js.skill_id = :skillId"
                    + "))",
            nativeQuery = true
    )
    Page<Long> searchPublicJobIds(
            @Param("rawKeyword") String rawKeyword,
            @Param("booleanQuery") String booleanQuery,
            @Param("workMode") String workMode,
            @Param("jobType") String jobType,
            @Param("location") String location,
            @Param("minSalary") BigDecimal minSalary,
            @Param("maxExp") Integer maxExp,
            @Param("skillId") Long skillId,
            @Param("today") LocalDate today,
            Pageable pageable
    );

    /**
     * Candidate retrieval for keyword-filtered Public Job Board searches using MySQL 8.0
     * {@code FULLTEXT INDEX idx_jobs_fulltext} (AND boolean mode) plus company and skill matching.
     * Returned IDs are verified and relevance-ranked by {@link JobSearchMatcher}.
     */
    @Query(
            value = "SELECT j.id FROM jobs j "
                    + "JOIN companies c ON c.id = j.company_id "
                    + "WHERE j.is_deleted = 0 "
                    + "AND j.status = 'OPEN' "
                    + "AND j.deadline >= :today "
                    + "AND ("
                    + "    (:booleanQuery IS NOT NULL AND MATCH(j.title, j.description) AGAINST (:booleanQuery IN BOOLEAN MODE)) "
                    + "    OR LOWER(j.title) LIKE LOWER(CONCAT('%', :rawKeyword, '%')) "
                    + "    OR LOWER(j.description) LIKE LOWER(CONCAT('%', :rawKeyword, '%')) "
                    + "    OR LOWER(c.name) LIKE LOWER(CONCAT('%', :rawKeyword, '%')) "
                    + "    OR (:primaryToken IS NOT NULL AND ("
                    + "        LOWER(j.title) LIKE LOWER(CONCAT('%', :primaryToken, '%')) "
                    + "        OR LOWER(c.name) LIKE LOWER(CONCAT('%', :primaryToken, '%')) "
                    + "        OR EXISTS ("
                    + "            SELECT 1 FROM job_skills js2 "
                    + "            JOIN skills s2 ON s2.id = js2.skill_id "
                    + "            WHERE js2.job_id = j.id "
                    + "            AND LOWER(s2.name) LIKE LOWER(CONCAT('%', :primaryToken, '%'))"
                    + "        )"
                    + "    ))"
                    + ") "
                    + "AND (:workMode IS NULL OR j.work_mode = :workMode) "
                    + "AND (:jobType IS NULL OR j.job_type = :jobType) "
                    + "AND (:location IS NULL OR LOWER(j.location) LIKE LOWER(CONCAT('%', :location, '%'))) "
                    + "AND (:minSalary IS NULL OR j.salary_max >= :minSalary) "
                    + "AND (:maxExp IS NULL OR j.min_experience_years <= :maxExp) "
                    + "AND (:skillId IS NULL OR EXISTS ("
                    + "    SELECT 1 FROM job_skills js WHERE js.job_id = j.id AND js.skill_id = :skillId"
                    + "))",
            nativeQuery = true
    )
    List<Long> searchPublicJobCandidateIds(
            @Param("rawKeyword") String rawKeyword,
            @Param("booleanQuery") String booleanQuery,
            @Param("primaryToken") String primaryToken,
            @Param("workMode") String workMode,
            @Param("jobType") String jobType,
            @Param("location") String location,
            @Param("minSalary") BigDecimal minSalary,
            @Param("maxExp") Integer maxExp,
            @Param("skillId") Long skillId,
            @Param("today") LocalDate today
    );

    /**
     * Marks all overdue active OPEN jobs as EXPIRED.
     */
    @Modifying
    @Query("UPDATE Job j SET j.status = com.jobfit.job.JobStatus.EXPIRED "
            + "WHERE j.deleted = false AND j.status = com.jobfit.job.JobStatus.OPEN AND j.deadline < :today")
    int markExpiredJobs(@Param("today") LocalDate today);
}
