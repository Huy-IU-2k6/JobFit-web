package com.jobfit.job;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Repository
public interface SavedJobRepository extends JpaRepository<SavedJob, SavedJob.SavedJobId> {

    List<SavedJob> findAllBySeekerIdOrderBySavedAtDesc(Long seekerId);

    Optional<SavedJob> findBySeekerIdAndJobId(Long seekerId, Long jobId);

    boolean existsBySeekerIdAndJobId(Long seekerId, Long jobId);

    void deleteBySeekerIdAndJobId(Long seekerId, Long jobId);

    default Set<Long> findSavedJobIdsBySeekerId(Long seekerId) {
        return findAllBySeekerIdOrderBySavedAtDesc(seekerId).stream()
                .map(SavedJob::getJobId)
                .collect(Collectors.toSet());
    }
}
