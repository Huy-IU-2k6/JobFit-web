package com.jobfit.job;

import com.jobfit.admin.audit.AuditLogService;
import com.jobfit.auth.Role;
import com.jobfit.auth.UserPrincipal;
import com.jobfit.common.HtmlSanitizer;
import com.jobfit.common.exception.BadRequestException;
import com.jobfit.common.exception.ConflictException;
import com.jobfit.common.exception.ForbiddenException;
import com.jobfit.common.exception.ResourceNotFoundException;
import com.jobfit.company.Company;
import com.jobfit.company.CompanyRepository;
import com.jobfit.job.dto.JobResponse;
import com.jobfit.job.dto.JobSkillRequest;
import com.jobfit.job.dto.JobUpsertRequest;
import com.jobfit.skill.Skill;
import com.jobfit.skill.SkillRepository;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CRUD lifecycle service for employer job postings, weighted skill associations,
 * slug uniqueness, salary validation, anti-IDOR enforcement, and audit logging.
 */
@Service
@RequiredArgsConstructor
public class JobCrudService {

    private final JobRepository jobRepository;
    private final CompanyRepository companyRepository;
    private final SkillRepository skillRepository;
    private final AuditLogService auditLogService;

    /**
     * Lists all active jobs owned by an employer across their companies.
     */
    @Transactional(readOnly = true)
    public List<JobResponse> listJobsByEmployer(Long employerId) {
        return jobRepository.findActiveByEmployerId(employerId).stream()
                .map(JobResponse::from)
                .toList();
    }

    /**
     * Lists all pending job postings awaiting Staff moderation.
     */
    @Transactional(readOnly = true)
    public List<JobResponse> listPendingJobsForModeration() {
        return jobRepository.findActiveByStatusOrderByCreatedAtDesc(JobStatus.PENDING).stream()
                .map(JobResponse::from)
                .toList();
    }

    /**
     * Creates a new DRAFT job posting under an employer-owned company.
     */
    @Transactional
    public JobResponse createJob(JobUpsertRequest req, UserPrincipal actor, String ipAddress) {
        validateSalary(req.salaryMin(), req.salaryMax());

        Company company = companyRepository.findByIdAndDeletedFalse(req.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Company", req.companyId()));
        enforceCompanyOwnership(company, actor);

        String cleanTitle = requireCleanText(req.title(), "Job title");
        String cleanDescription = requireCleanText(req.description(), "Job description");
        String cleanLocation = requireCleanText(req.location(), "Location");
        String slug = resolveUniqueSlug(req.slug(), cleanTitle, null);

        Job job = Job.builder()
                .company(company)
                .title(cleanTitle)
                .slug(slug)
                .description(cleanDescription)
                .jobType(normalizeOrDefault(req.jobType(), "FULL_TIME"))
                .workMode(normalizeOrDefault(req.workMode(), "HYBRID"))
                .salaryMin(req.salaryMin())
                .salaryMax(req.salaryMax())
                .minExperienceYears(req.minExperienceYears() != null ? req.minExperienceYears() : 0)
                .location(cleanLocation)
                .status(JobStatus.DRAFT)
                .deadline(req.deadline())
                .deleted(false)
                .build();

        Job saved = jobRepository.save(job);
        if (req.skills() != null && !req.skills().isEmpty()) {
            replaceJobSkills(saved, req.skills());
            saved = jobRepository.save(saved);
        }

        JobResponse response = JobResponse.from(saved);
        auditLogService.record(actor.getId(), "JOB", saved.getId(), "CREATE", null, response, ipAddress);
        return response;
    }

    /**
     * Updates an existing job posting after verifying ownership and business constraints.
     */
    @Transactional
    public JobResponse updateJob(Long id, JobUpsertRequest req, UserPrincipal actor, String ipAddress) {
        Job job = findActiveOrThrow(id);
        enforceJobOwnership(job, actor);
        validateSalary(req.salaryMin(), req.salaryMax());
        JobResponse before = JobResponse.from(job);

        if (req.companyId() != null && (job.getCompany() == null || !req.companyId().equals(job.getCompany().getId()))) {
            Company targetCompany = companyRepository.findByIdAndDeletedFalse(req.companyId())
                    .orElseThrow(() -> new ResourceNotFoundException("Company", req.companyId()));
            enforceCompanyOwnership(targetCompany, actor);
            job.setCompany(targetCompany);
        }

        String cleanTitle = requireCleanText(req.title(), "Job title");
        String cleanDescription = requireCleanText(req.description(), "Job description");
        String cleanLocation = requireCleanText(req.location(), "Location");

        job.setTitle(cleanTitle);
        if (req.slug() != null && !req.slug().isBlank()) {
            job.setSlug(resolveUniqueSlug(req.slug(), cleanTitle, id));
        }
        job.setDescription(cleanDescription);
        job.setJobType(normalizeOrDefault(req.jobType(), job.getJobType()));
        job.setWorkMode(normalizeOrDefault(req.workMode(), job.getWorkMode()));
        job.setSalaryMin(req.salaryMin());
        job.setSalaryMax(req.salaryMax());
        job.setMinExperienceYears(req.minExperienceYears() != null ? req.minExperienceYears() : job.getMinExperienceYears());
        job.setLocation(cleanLocation);
        job.setDeadline(req.deadline());

        if (job.getStatus() == JobStatus.REJECTED) {
            job.setStatus(JobStatus.DRAFT);
        }

        if (req.skills() != null) {
            replaceJobSkills(job, req.skills());
        }

        Job saved = jobRepository.save(job);
        JobResponse after = JobResponse.from(saved);
        auditLogService.record(actor.getId(), "JOB", saved.getId(), "UPDATE", before, after, ipAddress);
        return after;
    }

    /**
     * Soft-deletes a job posting after enforcing ownership (or Staff/Admin privilege).
     */
    @Transactional
    public void softDeleteJob(Long id, UserPrincipal actor, String ipAddress) {
        Job job = findActiveOrThrow(id);
        enforceJobOwnership(job, actor);

        JobResponse before = JobResponse.from(job);
        job.setDeleted(true);
        jobRepository.save(job);
        auditLogService.record(actor.getId(), "JOB", id, "SOFT_DELETE", before, null, ipAddress);
    }

    private Job findActiveOrThrow(Long id) {
        return jobRepository.findActiveDetailedById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Job", id));
    }

    private void replaceJobSkills(Job job, List<JobSkillRequest> skillRequests) {
        // Deduplicate by skillId while keeping the latest specified requirement/weight.
        Map<Long, JobSkillRequest> deduped = new LinkedHashMap<>();
        for (JobSkillRequest item : skillRequests) {
            deduped.put(item.skillId(), item);
        }

        Set<Long> requestedIds = deduped.keySet();
        Map<Long, Skill> skillsById = requestedIds.isEmpty()
                ? Map.of()
                : skillRepository.findByIdIn(requestedIds).stream()
                        .collect(Collectors.toMap(Skill::getId, Function.identity()));

        if (skillsById.size() != requestedIds.size()) {
            throw new BadRequestException("INVALID_SKILL_IDS", "One or more specified skill IDs do not exist.");
        }

        job.getSkills().clear();
        for (JobSkillRequest item : deduped.values()) {
            Skill skill = skillsById.get(item.skillId());
            RequirementType reqType = item.requirementType() != null
                    ? item.requirementType()
                    : RequirementType.REQUIRED;
            int weight = item.weight() != null ? item.weight() : 3;

            job.getSkills().add(JobSkill.builder()
                    .id(new JobSkillId(job.getId(), skill.getId()))
                    .job(job)
                    .skill(skill)
                    .requirementType(reqType)
                    .weight(weight)
                    .build());
        }
    }

    private void validateSalary(BigDecimal min, BigDecimal max) {
        if (min == null || max == null) {
            throw new BadRequestException("INVALID_SALARY", "Both salaryMin and salaryMax are required.");
        }
        if (min.compareTo(BigDecimal.ZERO) < 0 || max.compareTo(BigDecimal.ZERO) < 0) {
            throw new BadRequestException("INVALID_SALARY", "Salary bounds must be non-negative.");
        }
        if (max.compareTo(min) < 0) {
            throw new BadRequestException("INVALID_SALARY_RANGE", "Maximum salary must be greater than or equal to minimum salary.");
        }
    }

    private void enforceCompanyOwnership(Company company, UserPrincipal actor) {
        boolean isPrivileged = actor.getRole() == Role.ADMIN || actor.getRole() == Role.STAFF;
        if (!isPrivileged && !actor.getId().equals(company.getEmployerId())) {
            throw new ForbiddenException("You do not own the specified company.");
        }
    }

    private void enforceJobOwnership(Job job, UserPrincipal actor) {
        boolean isPrivileged = actor.getRole() == Role.ADMIN || actor.getRole() == Role.STAFF;
        if (!isPrivileged && !actor.getId().equals(job.getEmployerId())) {
            throw new ForbiddenException("You do not have permission to modify this job posting.");
        }
    }

    private String resolveUniqueSlug(String requestedSlug, String title, Long excludeJobId) {
        if (requestedSlug != null && !requestedSlug.isBlank()) {
            String normalized = slugify(requestedSlug);
            boolean taken = excludeJobId == null
                    ? jobRepository.existsBySlug(normalized)
                    : jobRepository.existsBySlugAndIdNot(normalized, excludeJobId);
            if (taken) {
                throw new ConflictException("SLUG_ALREADY_EXISTS", "A job with this slug already exists.");
            }
            return normalized;
        }
        String base = slugify(title);
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        return (base.isBlank() ? "job" : base) + "-" + suffix;
    }

    private String slugify(String raw) {
        String clean = HtmlSanitizer.sanitizePlainText(raw).toLowerCase(Locale.ROOT);
        String slug = clean.replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
        return slug.length() > 220 ? slug.substring(0, 220) : slug;
    }

    private String normalizeOrDefault(String value, String fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        return value.trim().toUpperCase(Locale.ROOT);
    }

    private String requireCleanText(String raw, String label) {
        String sanitized = HtmlSanitizer.sanitizePlainText(raw);
        if (sanitized.isBlank()) {
            throw new BadRequestException("INVALID_INPUT", label + " must not be blank.");
        }
        return sanitized;
    }
}
