package com.jobfit.job;

import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Spring Data JPA repository for {@link Job} postings.
 */
@Repository
public interface JobRepository extends JpaRepository<Job, Long> {

    /**
     * Loads a job with its company and weighted skill requirements in one query (avoids N+1 when scoring).
     */
    @EntityGraph(attributePaths = {"company", "skills", "skills.skill"})
    @Query("SELECT j FROM Job j WHERE j.id = :id")
    Optional<Job> findWithSkillsById(@Param("id") Long id);
}
