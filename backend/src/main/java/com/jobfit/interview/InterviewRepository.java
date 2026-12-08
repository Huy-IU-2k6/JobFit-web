package com.jobfit.interview;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Spring Data JPA repository for {@link Interview} slots.
 *
 * <p>Overlap queries implement the half-open interval test {@code existing_start < new_end AND
 * existing_end > new_start}, so back-to-back slots (14:00-15:00 then 15:00-16:00) do not conflict.
 * The interviewer query is served by {@code idx_interview_conflict (interviewer_id, status, scheduled_start,
 * scheduled_end)}.
 */
@Repository
public interface InterviewRepository extends JpaRepository<Interview, Long> {

    @Query("SELECT i FROM Interview i WHERE i.interviewerId = :interviewerId "
            + "AND i.status = com.jobfit.interview.InterviewStatus.SCHEDULED "
            + "AND i.scheduledStart < :end AND i.scheduledEnd > :start "
            + "AND (:excludeId IS NULL OR i.id <> :excludeId) "
            + "ORDER BY i.scheduledStart")
    List<Interview> findInterviewerConflicts(
            @Param("interviewerId") Long interviewerId,
            @Param("start") LocalDateTime start,
            @Param("end") LocalDateTime end,
            @Param("excludeId") Long excludeId
    );

    @Query("SELECT i FROM Interview i WHERE i.application.seeker.id = :seekerId "
            + "AND i.status = com.jobfit.interview.InterviewStatus.SCHEDULED "
            + "AND i.scheduledStart < :end AND i.scheduledEnd > :start "
            + "AND (:excludeId IS NULL OR i.id <> :excludeId) "
            + "ORDER BY i.scheduledStart")
    List<Interview> findSeekerConflicts(
            @Param("seekerId") Long seekerId,
            @Param("start") LocalDateTime start,
            @Param("end") LocalDateTime end,
            @Param("excludeId") Long excludeId
    );

    @EntityGraph(attributePaths = {"application", "application.job", "application.job.company", "application.seeker"})
    @Query("SELECT i FROM Interview i WHERE i.id = :id")
    Optional<Interview> findDetailedById(@Param("id") Long id);

    @EntityGraph(attributePaths = {"application", "application.job", "application.job.company", "application.seeker"})
    @Query("SELECT i FROM Interview i WHERE i.application.seeker.id = :seekerId "
            + "AND (:status IS NULL OR i.status = :status) "
            + "AND (:from IS NULL OR i.scheduledStart >= :from)")
    Page<Interview> findForSeeker(
            @Param("seekerId") Long seekerId,
            @Param("status") InterviewStatus status,
            @Param("from") LocalDateTime from,
            Pageable pageable
    );

    @EntityGraph(attributePaths = {"application", "application.job", "application.job.company", "application.seeker"})
    @Query("SELECT i FROM Interview i WHERE i.interviewerId = :interviewerId "
            + "AND (:status IS NULL OR i.status = :status) "
            + "AND (:from IS NULL OR i.scheduledStart >= :from)")
    Page<Interview> findForInterviewer(
            @Param("interviewerId") Long interviewerId,
            @Param("status") InterviewStatus status,
            @Param("from") LocalDateTime from,
            Pageable pageable
    );

    @EntityGraph(attributePaths = {"application", "application.job", "application.job.company", "application.seeker"})
    @Query("SELECT i FROM Interview i WHERE i.application.id = :applicationId ORDER BY i.scheduledStart")
    List<Interview> findByApplicationId(@Param("applicationId") Long applicationId);

    long countByApplicationIdAndStatus(Long applicationId, InterviewStatus status);

    /**
     * Scheduled interviews starting within the reminder window that have not been reminded yet.
     */
    @EntityGraph(attributePaths = {"application", "application.job", "application.job.company", "application.seeker"})
    @Query("SELECT i FROM Interview i WHERE i.status = com.jobfit.interview.InterviewStatus.SCHEDULED "
            + "AND i.reminderSent = false AND i.scheduledStart > :now AND i.scheduledStart <= :until "
            + "ORDER BY i.scheduledStart")
    List<Interview> findDueForReminder(@Param("now") LocalDateTime now, @Param("until") LocalDateTime until);
}
