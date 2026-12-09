package com.jobfit.skill;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Spring Data JPA repository for {@link Skill} taxonomy entries.
 */
@Repository
public interface SkillRepository extends JpaRepository<Skill, Long> {

    List<Skill> findAllByOrderByNameAsc();

    List<Skill> findByIdIn(Collection<Long> ids);

    boolean existsByNameIgnoreCase(String name);

    boolean existsByNameIgnoreCaseAndIdNot(String name, Long id);

    /**
     * Checks whether a skill is currently referenced by any non-deleted OPEN job posting.
     */
    @Query("SELECT COUNT(js) > 0 FROM JobSkill js "
            + "WHERE js.skill.id = :skillId "
            + "AND js.job.deleted = false "
            + "AND js.job.status = com.jobfit.job.JobStatus.OPEN")
    boolean isSkillUsedByOpenJob(@Param("skillId") Long skillId);
}
