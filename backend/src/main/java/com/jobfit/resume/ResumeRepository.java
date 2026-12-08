package com.jobfit.resume;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Spring Data JPA repository for {@link Resume} entities (soft-deleted rows are always excluded).
 */
@Repository
public interface ResumeRepository extends JpaRepository<Resume, Long> {

    @EntityGraph(attributePaths = {"skills", "skills.skill"})
    @Query("SELECT DISTINCT r FROM Resume r WHERE r.seekerId = :seekerId AND r.deleted = false "
            + "ORDER BY r.defaultResume DESC, r.updatedAt DESC")
    List<Resume> findActiveBySeekerId(@Param("seekerId") Long seekerId);

    @EntityGraph(attributePaths = {"skills", "skills.skill"})
    @Query("SELECT r FROM Resume r WHERE r.id = :id AND r.deleted = false")
    Optional<Resume> findActiveById(@Param("id") Long id);

    long countBySeekerIdAndDeletedFalse(Long seekerId);

    Optional<Resume> findFirstBySeekerIdAndDeletedFalseOrderByUpdatedAtDesc(Long seekerId);

    /**
     * Clears the default flag on all of a seeker's resumes (exactly one default is re-assigned afterwards).
     */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE Resume r SET r.defaultResume = false WHERE r.seekerId = :seekerId AND r.defaultResume = true")
    int clearDefault(@Param("seekerId") Long seekerId);
}
