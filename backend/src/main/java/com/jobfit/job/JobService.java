package com.jobfit.job;

import com.jobfit.admin.audit.AuditLogService;
import com.jobfit.application.ApplicationRepository;
import com.jobfit.auth.Role;
import com.jobfit.auth.UserPrincipal;
import com.jobfit.auth.UserRepository;
import com.jobfit.common.HtmlSanitizer;
import com.jobfit.common.PageResponse;
import com.jobfit.common.exception.BadRequestException;
import com.jobfit.common.exception.ConflictException;
import com.jobfit.common.exception.ForbiddenException;
import com.jobfit.common.exception.ResourceNotFoundException;
import com.jobfit.job.dto.JobResponse;
import com.jobfit.notification.AfterCommit;
import com.jobfit.notification.EmailService;
import com.jobfit.notification.NotificationService;
import com.jobfit.notification.NotificationType;
import com.jobfit.resume.Resume;
import com.jobfit.resume.ResumeRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Search, recommendation, moderation workflow, and expiration business logic for job postings.
 */
@Service
@RequiredArgsConstructor
public class JobService {

    private static final Set<Integer> ALLOWED_PAGE_SIZES = Set.of(10, 20, 50, 100);
    private static final int RECOMMENDATION_LIMIT = 10;

    private final JobRepository jobRepository;
    private final SavedJobRepository savedJobRepository;
    private final ResumeRepository resumeRepository;
    private final ApplicationRepository applicationRepository;
    private final JobMatchService jobMatchService;
    private final TfIdfSimilarityService tfIdfSimilarityService;
    private final JobSearchMatcher jobSearchMatcher;
    private final NotificationService notificationService;
    private final UserRepository userRepository;
    private final EmailService emailService;
    private final AuditLogService auditLogService;
    private final Clock clock;

    /**
     * Normalizes public job search pagination and whitelists database sort columns to prevent SQL injection.
     */
    public Pageable normalizePageable(int page, int size, String sortBy, String direction) {
        int safePage = Math.max(0, page);
        int safeSize = ALLOWED_PAGE_SIZES.contains(size) ? size : 10;

        String sortColumn = switch (sortBy == null ? "" : sortBy.trim()) {
            case "relevance" -> "relevance";
            case "salaryMax", "salary_max" -> "salary_max";
            case "salaryMin", "salary_min" -> "salary_min";
            case "deadline" -> "deadline";
            case "title" -> "title";
            default -> "created_at";
        };

        Sort.Direction dir = "asc".equalsIgnoreCase(direction) ? Sort.Direction.ASC : Sort.Direction.DESC;
        return PageRequest.of(safePage, safeSize, Sort.by(dir, sortColumn));
    }

    /**
     * Searches public OPEN non-expired jobs using MySQL 8.0 FULLTEXT search + 6 filters,
     * applying field-weighted multi-term precision verification and relevance ranking when a
     * keyword is provided, and batch-fetching company and skills without N+1 queries.
     */
    @Transactional(readOnly = true)
    public PageResponse<JobResponse> searchJobs(
            String q,
            String workMode,
            String jobType,
            String location,
            BigDecimal minSalary,
            Integer maxExp,
            Long skillId,
            Pageable pageable,
            UserPrincipal viewer
    ) {
        String cleanKeyword = emptyToNull(q);
        String cleanWorkMode = emptyToUpperNull(workMode);
        String cleanJobType = emptyToUpperNull(jobType);
        String cleanLocation = emptyToNull(location);
        LocalDate today = LocalDate.now(clock);

        List<Job> pageJobs;
        long totalElements;

        if (cleanKeyword == null) {
            Pageable sqlPageable = sanitizeSqlPageable(pageable);
            Page<Long> idPage = jobRepository.searchPublicJobIds(
                    null,
                    null,
                    cleanWorkMode,
                    cleanJobType,
                    cleanLocation,
                    minSalary,
                    maxExp,
                    skillId,
                    today,
                    sqlPageable
            );
            totalElements = idPage.getTotalElements();
            List<Long> ids = idPage.getContent();
            if (ids.isEmpty()) {
                return PageResponse.from(new PageImpl<>(List.of(), sqlPageable, totalElements));
            }
            Map<Long, Job> jobsById = jobRepository.findAllWithDetailsByIdIn(ids).stream()
                    .collect(Collectors.toMap(Job::getId, Function.identity()));
            pageJobs = ids.stream()
                    .map(jobsById::get)
                    .filter(Objects::nonNull)
                    .toList();
        } else {
            String booleanQuery = buildFulltextBooleanQuery(cleanKeyword);
            List<String> queryTokens = jobSearchMatcher.tokenizeQuery(cleanKeyword);
            String primaryToken = queryTokens.isEmpty() ? null : queryTokens.get(0);

            List<Long> candidateIds = jobRepository.searchPublicJobCandidateIds(
                    cleanKeyword,
                    booleanQuery,
                    primaryToken,
                    cleanWorkMode,
                    cleanJobType,
                    cleanLocation,
                    minSalary,
                    maxExp,
                    skillId,
                    today
            );
            if (candidateIds.isEmpty()) {
                return PageResponse.from(new PageImpl<>(List.of(), pageable, 0));
            }

            List<Job> candidates = jobRepository.findAllWithDetailsByIdIn(candidateIds);
            List<RankedJob> matched = candidates.stream()
                    .map(job -> new RankedJob(job, jobSearchMatcher.scoreRelevance(job, cleanKeyword)))
                    .filter(r -> r.relevanceScore() > 0.0)
                    .sorted(buildRankedJobComparator(pageable))
                    .toList();

            totalElements = matched.size();
            int start = (int) Math.min(pageable.getOffset(), totalElements);
            int end = (int) Math.min(start + pageable.getPageSize(), totalElements);
            pageJobs = matched.subList(start, end).stream()
                    .map(RankedJob::job)
                    .toList();
        }

        Set<Long> savedJobIds = (viewer != null && viewer.getRole() == Role.JOB_SEEKER)
                ? savedJobRepository.findSavedJobIdsBySeekerId(viewer.getId())
                : Set.of();

        Resume primaryResume = (viewer != null && viewer.getRole() == Role.JOB_SEEKER)
                ? findPrimaryResume(viewer.getId())
                : null;
        Map<Long, Double> textSimilarities = (primaryResume != null && !pageJobs.isEmpty())
                ? tfIdfSimilarityService.computeSimilarities(buildResumeDocument(primaryResume), pageJobs)
                : Map.of();

        List<JobResponse> ordered = pageJobs.stream()
                .map(job -> {
                    MatchResult match = primaryResume != null
                            ? computeMatch(job, primaryResume, textSimilarities.getOrDefault(job.getId(), 0.0))
                            : null;
                    return JobResponse.from(job, match, savedJobIds.contains(job.getId()));
                })
                .toList();

        return PageResponse.from(new PageImpl<>(ordered, pageable, totalElements));
    }

    /**
     * Retrieves detailed information for a single active job, enriching with live Match Score
     * and bookmark status when viewed by an authenticated JOB_SEEKER.
     */
    @Transactional(readOnly = true)
    public JobResponse getJobDetail(Long id, UserPrincipal viewer) {
        Job job = jobRepository.findActiveDetailedById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Job", id));

        // Non-OPEN jobs are only visible to their owning employer, Staff, or Admin.
        if (job.getStatus() != JobStatus.OPEN) {
            boolean canView = viewer != null && (viewer.getRole() == Role.ADMIN
                    || viewer.getRole() == Role.STAFF
                    || viewer.getId().equals(job.getEmployerId()));
            if (!canView) {
                throw new ResourceNotFoundException("Job", id);
            }
        }

        MatchResult matchResult = null;
        boolean isSaved = false;
        if (viewer != null && viewer.getRole() == Role.JOB_SEEKER) {
            isSaved = savedJobRepository.existsBySeekerIdAndJobId(viewer.getId(), id);
            Resume primaryResume = findPrimaryResume(viewer.getId());
            if (primaryResume != null) {
                Map<Long, Double> textSim = tfIdfSimilarityService.computeSimilarities(
                        buildResumeDocument(primaryResume), List.of(job));
                matchResult = computeMatch(job, primaryResume, textSim.getOrDefault(job.getId(), 0.0));
            }
        }

        return JobResponse.from(job, matchResult, isSaved);
    }

    /**
     * Ranks up to Top 10 unapplied OPEN jobs for a job seeker using their default resume skills,
     * weighted {@link JobMatchService} scoring, and saved-job skill affinity as a tie-breaker.
     */
    @Transactional(readOnly = true)
    public List<JobResponse> recommendJobs(Long seekerId) {
        LocalDate today = LocalDate.now(clock);
        List<Job> openJobs = jobRepository.findOpenJobsForRecommendation(today);
        if (openJobs.isEmpty()) {
            return List.of();
        }

        Set<Long> appliedJobIds = applicationRepository.findAppliedJobIdsBySeekerId(seekerId);
        Set<Long> savedJobIds = savedJobRepository.findSavedJobIdsBySeekerId(seekerId);
        Resume primaryResume = findPrimaryResume(seekerId);

        // Collect skill IDs from already-saved jobs for lightweight preference affinity.
        Set<Long> savedAffinitySkillIds = new HashSet<>();
        if (!savedJobIds.isEmpty()) {
            for (Job saved : jobRepository.findAllWithDetailsByIdIn(savedJobIds)) {
                saved.getSkills().forEach(js -> {
                    if (js.getSkill() != null) {
                        savedAffinitySkillIds.add(js.getSkill().getId());
                    }
                });
            }
        }

        List<Job> eligibleJobs = openJobs.stream()
                .filter(job -> !appliedJobIds.contains(job.getId()))
                .toList();
        if (eligibleJobs.isEmpty()) {
            return List.of();
        }

        // Compute TF-IDF cosine similarity across full CV text (including C++, frameworks, projects) vs job postings.
        String candidateText = buildResumeDocument(primaryResume);
        Map<Long, Double> textSimilarities = tfIdfSimilarityService.computeSimilarities(candidateText, eligibleJobs);

        record ScoredJob(
                Job job,
                MatchResult match,
                boolean hasDeclaredSkills,
                double hybridRankScore,
                int affinityHits
        ) {}

        return eligibleJobs.stream()
                .map(job -> {
                    double textSim = textSimilarities.getOrDefault(job.getId(), 0.0);
                    MatchResult match = primaryResume != null
                            ? computeMatch(job, primaryResume, textSim)
                            : jobMatchService.calculate(job, Set.of(), 0, null);
                    boolean hasSkills = job.getSkills() != null && !job.getSkills().isEmpty();
                    int affinity = (int) job.getSkills().stream()
                            .filter(js -> js.getSkill() != null && savedAffinitySkillIds.contains(js.getSkill().getId()))
                            .count();
                    double affinityBonus = Math.min(5.0, affinity * 1.5);
                    // Hybrid Content-Based score: 70% structured weighted match + 30% TF-IDF text cosine + saved affinity.
                    double hybridRank = hasSkills
                            ? 0.70 * match.score().doubleValue() + 0.30 * (textSim * 100.0) + affinityBonus
                            : match.score().doubleValue() + affinityBonus;
                    return new ScoredJob(job, match, hasSkills, hybridRank, affinity);
                })
                .sorted(Comparator
                        .comparing(ScoredJob::hasDeclaredSkills, Comparator.reverseOrder())
                        .thenComparing(ScoredJob::hybridRankScore, Comparator.reverseOrder())
                        .thenComparing((ScoredJob s) -> s.match().score(), Comparator.reverseOrder())
                        .thenComparing(Comparator.comparingInt(ScoredJob::affinityHits).reversed())
                        .thenComparing(s -> s.job().getCreatedAt(), Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(RECOMMENDATION_LIMIT)
                .map(s -> JobResponse.from(s.job(), s.match(), savedJobIds.contains(s.job().getId())))
                .toList();
    }

    /**
     * Submits a DRAFT or REJECTED job posting to the Staff moderation queue (status -> PENDING).
     */
    @Transactional
    public JobResponse submitForApproval(Long jobId, UserPrincipal actor, String ipAddress) {
        Job job = jobRepository.findActiveDetailedById(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Job", jobId));

        if (actor.getRole() != Role.ADMIN && !actor.getId().equals(job.getEmployerId())) {
            throw new ForbiddenException("You do not own this job posting.");
        }
        if (job.getStatus() != JobStatus.DRAFT && job.getStatus() != JobStatus.REJECTED) {
            throw new ConflictException(
                    "INVALID_JOB_TRANSITION",
                    "Only DRAFT or REJECTED jobs can be submitted for Staff approval."
            );
        }

        JobStatus previous = job.getStatus();
        job.setStatus(JobStatus.PENDING);
        Job saved = jobRepository.save(job);
        auditLogService.record(
                actor.getId(),
                "JOB",
                saved.getId(),
                "SUBMIT_FOR_APPROVAL",
                Map.of("status", previous.name()),
                Map.of("status", saved.getStatus().name()),
                ipAddress
        );
        return JobResponse.from(saved);
    }

    /**
     * Closes an OPEN job posting manually (Employer owner or Admin).
     */
    @Transactional
    public JobResponse closeJob(Long jobId, UserPrincipal actor, String ipAddress) {
        Job job = jobRepository.findActiveDetailedById(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Job", jobId));

        if (actor.getRole() != Role.ADMIN && actor.getRole() != Role.STAFF
                && !actor.getId().equals(job.getEmployerId())) {
            throw new ForbiddenException("You do not own this job posting.");
        }
        if (job.getStatus() != JobStatus.OPEN) {
            throw new ConflictException("INVALID_JOB_TRANSITION", "Only OPEN jobs can be closed.");
        }

        job.setStatus(JobStatus.CLOSED);
        Job saved = jobRepository.save(job);
        auditLogService.record(
                actor.getId(),
                "JOB",
                saved.getId(),
                "CLOSE",
                Map.of("status", JobStatus.OPEN.name()),
                Map.of("status", JobStatus.CLOSED.name()),
                ipAddress
        );
        return JobResponse.from(saved);
    }

    /**
     * Approves or rejects a PENDING job posting (Staff/Admin), sending an SSE notification
     * to the owning employer and writing an immutable audit log entry.
     */
    @Transactional
    public JobResponse moderateJob(
            Long jobId,
            String action,
            String reason,
            Long staffId,
            String ipAddress
    ) {
        Job job = jobRepository.findActiveDetailedById(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Job", jobId));

        if (job.getStatus() != JobStatus.PENDING) {
            throw new ConflictException("JOB_NOT_PENDING", "Only PENDING jobs can be moderated.");
        }

        Long employerId = job.getEmployerId();
        String normalizedAction = action == null ? "" : action.trim().toUpperCase(Locale.ROOT);
        String cleanReason = (reason != null && !reason.isBlank()) ? HtmlSanitizer.sanitizePlainText(reason) : null;

        if ("APPROVE".equals(normalizedAction)) {
            job.setStatus(JobStatus.OPEN);
            Job saved = jobRepository.save(job);
            if (employerId != null) {
                String title = "Job Approved";
                String message = "Your job '" + saved.getTitle() + "' has been approved and is now OPEN.";
                notificationService.notify(
                        employerId,
                        NotificationType.JOB_APPROVED,
                        title,
                        message,
                        "JOB",
                        saved.getId()
                );
                userRepository.findById(employerId).ifPresent(employer -> {
                    String recipientEmail = employer.getEmail();
                    AfterCommit.run(() -> emailService.sendText(recipientEmail, "[JobFit] " + title, message));
                });
            }
            auditLogService.record(
                    staffId,
                    "JOB",
                    saved.getId(),
                    "MODERATE_APPROVE",
                    Map.of("status", JobStatus.PENDING.name()),
                    Map.of("status", JobStatus.OPEN.name()),
                    ipAddress
            );
            return JobResponse.from(saved);
        }

        if ("REJECT".equals(normalizedAction)) {
            job.setStatus(JobStatus.REJECTED);
            Job saved = jobRepository.save(job);
            if (employerId != null) {
                String detail = cleanReason != null ? " Reason: " + cleanReason : "";
                String title = "Job Rejected";
                String message = "Your job '" + saved.getTitle() + "' was rejected." + detail;
                notificationService.notify(
                        employerId,
                        NotificationType.JOB_REJECTED,
                        title,
                        message,
                        "JOB",
                        saved.getId()
                );
                userRepository.findById(employerId).ifPresent(employer -> {
                    String recipientEmail = employer.getEmail();
                    AfterCommit.run(() -> emailService.sendText(recipientEmail, "[JobFit] " + title, message));
                });
            }
            auditLogService.record(
                    staffId,
                    "JOB",
                    saved.getId(),
                    "MODERATE_REJECT",
                    Map.of("status", JobStatus.PENDING.name()),
                    Map.of("status", JobStatus.REJECTED.name(), "reason", cleanReason == null ? "" : cleanReason),
                    ipAddress
            );
            return JobResponse.from(saved);
        }

        throw new BadRequestException("INVALID_MODERATION_ACTION", "Action must be APPROVE or REJECT.");
    }

    /**
     * Marks all overdue OPEN jobs whose deadline is before today as EXPIRED.
     */
    @Transactional
    public int expireOverdueJobs() {
        return jobRepository.markExpiredJobs(LocalDate.now(clock));
    }

    /**
     * Converts free-text search input into a safe MySQL FULLTEXT BOOLEAN MODE query using strict
     * AND semantics ({@code +token*}) after stripping operator characters.
     */
    static String buildFulltextBooleanQuery(String rawKeyword) {
        if (rawKeyword == null || rawKeyword.isBlank()) {
            return null;
        }
        String sanitized = rawKeyword.replaceAll("[+\\-<>()~*\"@]", " ").trim();
        if (sanitized.isBlank()) {
            return null;
        }
        String query = java.util.Arrays.stream(sanitized.split("\\s+"))
                .filter(token -> token.length() >= 3)
                .map(token -> "+" + token + "*")
                .collect(Collectors.joining(" "));
        return query.isBlank() ? null : query;
    }

    private Pageable sanitizeSqlPageable(Pageable pageable) {
        Sort.Order firstOrder = pageable.getSort().stream().findFirst().orElse(null);
        if (firstOrder != null && "relevance".equalsIgnoreCase(firstOrder.getProperty())) {
            return PageRequest.of(
                    pageable.getPageNumber(),
                    pageable.getPageSize(),
                    Sort.by(Sort.Direction.DESC, "created_at")
            );
        }
        return pageable;
    }

    private Comparator<RankedJob> buildRankedJobComparator(Pageable pageable) {
        Sort.Order order = pageable.getSort().stream().findFirst().orElse(null);
        String property = order != null ? order.getProperty() : "relevance";
        boolean ascending = order != null && order.isAscending();

        Comparator<RankedJob> byRelevanceDesc = Comparator.comparingDouble(RankedJob::relevanceScore).reversed();
        Comparator<RankedJob> byCreatedDesc = Comparator.comparing(
                (RankedJob r) -> r.job().getCreatedAt(),
                Comparator.nullsLast(Comparator.reverseOrder())
        );
        Comparator<RankedJob> byIdDesc = Comparator.comparing(
                (RankedJob r) -> r.job().getId(),
                Comparator.nullsLast(Comparator.reverseOrder())
        );

        Comparator<RankedJob> primary = switch (property) {
            case "salary_max" -> {
                Comparator<RankedJob> cmp = Comparator.comparing(
                        r -> r.job().getSalaryMax() == null ? BigDecimal.ZERO : r.job().getSalaryMax());
                yield ascending ? cmp : cmp.reversed();
            }
            case "salary_min" -> {
                Comparator<RankedJob> cmp = Comparator.comparing(
                        r -> r.job().getSalaryMin() == null ? BigDecimal.ZERO : r.job().getSalaryMin());
                yield ascending ? cmp : cmp.reversed();
            }
            case "deadline" -> {
                Comparator<RankedJob> cmp = Comparator.comparing(
                        r -> r.job().getDeadline(),
                        Comparator.nullsLast(Comparator.naturalOrder()));
                yield ascending ? cmp : cmp.reversed();
            }
            case "title" -> {
                Comparator<RankedJob> cmp = Comparator.comparing(
                        r -> r.job().getTitle() == null ? "" : r.job().getTitle().toLowerCase(Locale.ROOT));
                yield ascending ? cmp : cmp.reversed();
            }
            case "created_at" -> {
                Comparator<RankedJob> cmp = Comparator.comparing(
                        r -> r.job().getCreatedAt(),
                        Comparator.nullsLast(Comparator.naturalOrder()));
                yield ascending ? cmp : cmp.reversed();
            }
            default -> byRelevanceDesc;
        };

        return primary
                .thenComparing(byRelevanceDesc)
                .thenComparing(byCreatedDesc)
                .thenComparing(byIdDesc);
    }

    private record RankedJob(Job job, double relevanceScore) {
    }

    private String buildResumeDocument(Resume resume) {
        if (resume == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        if (resume.getTitle() != null) {
            sb.append(resume.getTitle()).append(' ');
        }
        if (resume.getSummary() != null) {
            sb.append(resume.getSummary()).append(' ');
        }
        if (resume.getSkills() != null) {
            resume.getSkills().forEach(rs -> {
                if (rs.getSkill() != null && rs.getSkill().getName() != null) {
                    sb.append(rs.getSkill().getName()).append(' ').append(rs.getSkill().getName()).append(' ');
                }
            });
        }
        if (resume.getParsedText() != null) {
            sb.append(resume.getParsedText());
        }
        return sb.toString();
    }

    private Resume findPrimaryResume(Long seekerId) {
        List<Resume> resumes = resumeRepository.findActiveBySeekerId(seekerId);
        return resumes.isEmpty() ? null : resumes.get(0);
    }

    private MatchResult computeMatch(Job job, Resume resume, double textSimilarity) {
        Set<Long> resumeSkillIds = resume.getSkills() == null
                ? Set.of()
                : resume.getSkills().stream()
                        .filter(rs -> rs.getSkill() != null)
                        .map(rs -> rs.getSkill().getId())
                        .collect(Collectors.toSet());
        MatchResult base = jobMatchService.calculate(
                job,
                resumeSkillIds,
                resume.getYearsOfExperience(),
                resume.getExpectedSalary()
        );
        // When a job declares no structured skills (e.g. non-IT Supply Chain roles), replace the
        // default 100% skill component with real TF-IDF text similarity so unrelated jobs never show 100%.
        boolean hasDeclaredSkills = job.getSkills() != null && !job.getSkills().isEmpty();
        if (!hasDeclaredSkills) {
            double semanticSkillMatch = Math.min(1.0, Math.max(0.0, textSimilarity * 2.0));
            double roundedSemantic = BigDecimal.valueOf(semanticSkillMatch)
                    .setScale(4, RoundingMode.HALF_UP)
                    .doubleValue();
            double raw = 100.0 * (0.60 * semanticSkillMatch + 0.25 * base.experienceMatch() + 0.15 * base.salaryFit());
            BigDecimal adjustedScore = BigDecimal.valueOf(Math.min(100.0, Math.max(0.0, raw)))
                    .setScale(2, RoundingMode.HALF_UP);
            return new MatchResult(
                    adjustedScore,
                    roundedSemantic,
                    base.experienceMatch(),
                    base.salaryFit(),
                    base.matchedSkills(),
                    base.missingRequiredSkills()
            );
        }
        return base;
    }

    private String emptyToNull(String val) {
        return (val == null || val.isBlank()) ? null : val.trim();
    }

    private String emptyToUpperNull(String val) {
        return (val == null || val.isBlank()) ? null : val.trim().toUpperCase(Locale.ROOT);
    }
}
