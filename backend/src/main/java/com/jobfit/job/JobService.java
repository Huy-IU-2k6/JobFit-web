package com.jobfit.job;

import com.jobfit.notification.NotificationService;
import com.jobfit.notification.NotificationType;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class JobService {

    private static final Set<Integer> ALLOWED_PAGE_SIZES = Set.of(10, 20, 50, 100);

    private final JobRepository jobRepository;
    private final NotificationService notificationService;

    public Pageable normalizePageable(int page, int size, String sortBy, String direction) {
        int safePage = Math.max(0, page);
        int safeSize = ALLOWED_PAGE_SIZES.contains(size) ? size : 10;

        String sortField = switch (sortBy == null ? "" : sortBy) {
            case "salaryMax", "salary_max" -> "salary_max";
            case "deadline" -> "deadline";
            case "title" -> "title";
            default -> "created_at";
        };

        Sort.Direction dir = "asc".equalsIgnoreCase(direction) ? Sort.Direction.ASC : Sort.Direction.DESC;
        return PageRequest.of(safePage, safeSize, Sort.by(dir, sortField));
    }

    @Transactional(readOnly = true)
    public Page<Job> searchJobs(
            String q,
            String workMode,
            String jobType,
            String location,
            BigDecimal minSalary,
            Integer minExp,
            Long skillId,
            Pageable pageable
    ) {
        String cleanQ = emptyToNull(q);
        // Nếu dùng FULLTEXT BOOLEAN MODE, thêm '*' ở cuối từ để hỗ trợ tiền tố
        String booleanQuery = cleanQ != null ? cleanQ + "*" : null;

        return jobRepository.searchPublicJobs(
                booleanQuery,
                emptyToNull(workMode),
                emptyToNull(jobType),
                emptyToNull(location),
                minSalary,
                minExp,
                skillId,
                pageable
        );
    }

    @Transactional
    public Job submitForApproval(Long jobId, Long employerId) {
        Job job = jobRepository.findByIdAndIsDeletedFalse(jobId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Job not found"));

        if (job.getCompany() == null || !employerId.equals(job.getCompany().getEmployerId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not owner of this job");
        }

        if (!"DRAFT".equals(job.getStatus()) && !"REJECTED".equals(job.getStatus())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Only DRAFT or REJECTED jobs can be submitted for approval"
            );
        }

        job.setStatus("PENDING");
        return jobRepository.save(job);
    }

    @Transactional
    public Job moderateJob(Long jobId, String action, String reason) {
        Job job = jobRepository.findByIdAndIsDeletedFalse(jobId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Job not found"));

        if (!"PENDING".equals(job.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only PENDING jobs can be moderated");
        }

        Long employerId = job.getCompany() != null ? job.getCompany().getEmployerId() : null;

        if ("APPROVE".equalsIgnoreCase(action)) {
            job.setStatus("OPEN");
            Job saved = jobRepository.save(job);
            if (employerId != null) {
                notificationService.notify(
                        employerId,
                        NotificationType.JOB_APPROVED,
                        "Job Approved",
                        "Your job '" + saved.getTitle() + "' has been approved and is now OPEN."
                );
            }
            return saved;
        } else if ("REJECT".equalsIgnoreCase(action)) {
            job.setStatus("REJECTED");
            Job saved = jobRepository.save(job);
            if (employerId != null) {
                String detail = (reason != null && !reason.isBlank()) ? " Reason: " + reason.trim() : "";
                notificationService.notify(
                        employerId,
                        NotificationType.JOB_REJECTED,
                        "Job Rejected",
                        "Your job '" + saved.getTitle() + "' was rejected." + detail
                );
            }
            return saved;
        } else {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Action must be APPROVE or REJECT");
        }
    }

    @Transactional
    public int expireOverdueJobs() {
        return jobRepository.markExpiredJobs(LocalDateTime.now());
    }

    private String emptyToNull(String val) {
        return (val == null || val.isBlank()) ? null : val.trim();
    }
}
