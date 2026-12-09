package com.jobfit.job;

import com.jobfit.company.Company;
import com.jobfit.company.CompanyRepository;
import com.jobfit.job.dto.JobUpsertRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;

@Service
@RequiredArgsConstructor
public class JobCrudService {

    private final JobRepository jobRepository;
    private final CompanyRepository companyRepository;

    @Transactional(readOnly = true)
    public Job getJobDetail(Long id) {
        return jobRepository.findByIdAndIsDeletedFalse(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Job not found"));
    }

    @Transactional(readOnly = true)
    public List<Job> listJobsByEmployer(Long employerId) {
        return jobRepository.findAll().stream()
                .filter(j -> Boolean.FALSE.equals(j.getIsDeleted()))
                .filter(j -> j.getCompany() != null && employerId.equals(j.getCompany().getEmployerId()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<Job> listPendingJobsForModeration() {
        return jobRepository.findAllByIsDeletedFalseAndStatusOrderByCreatedAtDesc("PENDING");
    }

    @Transactional
    public Job createJob(JobUpsertRequest req, Long currentUserId, boolean isPrivileged) {
        validateSalary(req.salaryMin(), req.salaryMax());

        Company company = companyRepository.findByIdAndIsDeletedFalse(req.companyId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Company not found"));

        if (!isPrivileged && !currentUserId.equals(company.getEmployerId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You do not own this company");
        }

        Job job = new Job();
        job.setCompany(company);
        applyFields(job, req, true);
        job.setStatus("DRAFT");
        job.setIsDeleted(false);

        return jobRepository.save(job);
    }

    @Transactional
    public Job updateJob(Long id, JobUpsertRequest req, Long currentUserId, boolean isPrivileged) {
        Job job = getJobDetail(id);
        checkJobOwner(job, currentUserId, isPrivileged);
        validateSalary(req.salaryMin(), req.salaryMax());

        if (req.companyId() != null && (job.getCompany() == null || !req.companyId().equals(job.getCompany().getId()))) {
            Company newCompany = companyRepository.findByIdAndIsDeletedFalse(req.companyId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Company not found"));
            if (!isPrivileged && !currentUserId.equals(newCompany.getEmployerId())) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You do not own target company");
            }
            job.setCompany(newCompany);
        }

        applyFields(job, req, false);
        if ("REJECTED".equals(job.getStatus())) {
            job.setStatus("DRAFT");
        }

        return jobRepository.save(job);
    }

    @Transactional
    public void softDeleteJob(Long id, Long currentUserId, boolean isPrivileged) {
        Job job = getJobDetail(id);
        checkJobOwner(job, currentUserId, isPrivileged);

        job.setIsDeleted(true);
        jobRepository.save(job);
    }

    private void validateSalary(BigDecimal min, BigDecimal max) {
        if (min != null && min.compareTo(BigDecimal.ZERO) < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "salaryMin must be >= 0");
        }
        if (max != null && max.compareTo(BigDecimal.ZERO) < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "salaryMax must be >= 0");
        }
        if (min != null && max != null && max.compareTo(min) < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "salaryMax must be >= salaryMin");
        }
    }

    private void checkJobOwner(Job job, Long currentUserId, boolean isPrivileged) {
        if (isPrivileged) return;
        if (job.getCompany() == null || !currentUserId.equals(job.getCompany().getEmployerId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not owner of this job");
        }
    }

    private void applyFields(Job job, JobUpsertRequest req, boolean isCreate) {
        job.setTitle(req.title().trim());

        if (req.slug() != null && !req.slug().isBlank()) {
            job.setSlug(req.slug().trim());
        } else if (isCreate) {
            String baseSlug = req.title().toLowerCase()
                    .replaceAll("[^a-z0-9]+", "-")
                    .replaceAll("(^-|-$)", "");
            job.setSlug((baseSlug.isBlank() ? "job" : baseSlug) + "-" + System.currentTimeMillis());
        }

        job.setDescription(req.description());
        job.setJobType(req.jobType().trim().toUpperCase());
        job.setWorkMode(req.workMode().trim().toUpperCase());
        job.setSalaryMin(req.salaryMin());
        job.setSalaryMax(req.salaryMax());
        job.setMinExperienceYears(req.minExperienceYears() != null ? req.minExperienceYears() : 0);
        job.setLocation(req.location() != null ? req.location().trim() : null);
        job.setDeadline(req.deadline());
    }
}
