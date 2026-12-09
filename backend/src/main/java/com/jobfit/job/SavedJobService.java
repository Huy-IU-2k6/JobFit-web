package com.jobfit.job;

import com.jobfit.common.HtmlSanitizer;
import com.jobfit.common.exception.BadRequestException;
import com.jobfit.common.exception.ResourceNotFoundException;
import com.jobfit.job.dto.JobResponse;
import com.jobfit.job.dto.SavedJobResponse;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Business logic for candidate job bookmarks ({@code saved_jobs}).
 */
@Service
@RequiredArgsConstructor
public class SavedJobService {

    private final SavedJobRepository savedJobRepository;
    private final JobRepository jobRepository;
    private final Clock clock;

    /**
     * Lists all jobs bookmarked by the candidate, hydrated with job details in one batch query.
     */
    @Transactional(readOnly = true)
    public List<SavedJobResponse> getSavedJobs(Long seekerId) {
        List<SavedJob> entries = savedJobRepository.findAllBySeekerIdOrderBySavedAtDesc(seekerId);
        if (entries.isEmpty()) {
            return List.of();
        }
        Set<Long> jobIds = entries.stream().map(SavedJob::getJobId).collect(Collectors.toSet());
        Map<Long, Job> jobsById = jobRepository.findAllWithDetailsByIdIn(jobIds).stream()
                .filter(job -> !job.isDeleted())
                .collect(Collectors.toMap(Job::getId, Function.identity()));

        return entries.stream()
                .filter(entry -> jobsById.containsKey(entry.getJobId()))
                .map(entry -> SavedJobResponse.from(entry, JobResponse.from(jobsById.get(entry.getJobId()), null, true)))
                .toList();
    }

    /**
     * Saves or updates a bookmark note for an OPEN job posting.
     */
    @Transactional
    public SavedJobResponse saveOrUpdateJob(Long seekerId, Long jobId, String note) {
        Job job = jobRepository.findActiveDetailedById(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Job", jobId));

        if (job.getStatus() != JobStatus.OPEN) {
            throw new BadRequestException("JOB_NOT_OPEN", "Only OPEN jobs can be bookmarked.");
        }

        SavedJob saved = savedJobRepository.findBySeekerIdAndJobId(seekerId, jobId)
                .orElseGet(() -> {
                    SavedJob item = new SavedJob();
                    item.setSeekerId(seekerId);
                    item.setJobId(jobId);
                    item.setSavedAt(LocalDateTime.now(clock));
                    return item;
                });

        String cleanNote = (note == null || note.isBlank()) ? null : HtmlSanitizer.sanitizePlainText(note);
        saved.setNote(cleanNote);
        SavedJob persisted = savedJobRepository.save(saved);

        return SavedJobResponse.from(persisted, JobResponse.from(job, null, true));
    }

    /**
     * Removes a job from the candidate's bookmarks.
     */
    @Transactional
    public void unsaveJob(Long seekerId, Long jobId) {
        if (!savedJobRepository.existsBySeekerIdAndJobId(seekerId, jobId)) {
            throw new ResourceNotFoundException("SavedJob", jobId);
        }
        savedJobRepository.deleteBySeekerIdAndJobId(seekerId, jobId);
    }
}
