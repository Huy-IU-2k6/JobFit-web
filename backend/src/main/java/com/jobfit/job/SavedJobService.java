package com.jobfit.job;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class SavedJobService {

    private final SavedJobRepository savedJobRepository;
    private final JobRepository jobRepository;

    @Transactional(readOnly = true)
    public List<SavedJob> getSavedJobs(Long seekerId) {
        return savedJobRepository.findAllBySeekerIdOrderBySavedAtDesc(seekerId);
    }

    @Transactional(readOnly = true)
    public Set<Long> getSavedJobIds(Long seekerId) {
        return savedJobRepository.findSavedJobIdsBySeekerId(seekerId);
    }

    @Transactional
    public SavedJob saveOrUpdateJob(Long seekerId, Long jobId, String note) {
        Job job = jobRepository.findByIdAndIsDeletedFalse(jobId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Job not found"));

        if (!"OPEN".equals(job.getStatus())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only OPEN jobs can be saved");
        }

        SavedJob saved = savedJobRepository.findBySeekerIdAndJobId(seekerId, jobId)
                .orElseGet(() -> {
                    SavedJob newItem = new SavedJob();
                    newItem.setSeekerId(seekerId);
                    newItem.setJobId(jobId);
                    newItem.setSavedAt(LocalDateTime.now());
                    return newItem;
                });

        if (note != null) {
            String trimmed = note.trim();
            saved.setNote(trimmed.isEmpty() ? null : trimmed);
        }

        return savedJobRepository.save(saved);
    }

    @Transactional
    public void unsaveJob(Long seekerId, Long jobId) {
        if (!savedJobRepository.existsBySeekerIdAndJobId(seekerId, jobId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Saved job not found");
        }
        savedJobRepository.deleteBySeekerIdAndJobId(seekerId, jobId);
    }
}
