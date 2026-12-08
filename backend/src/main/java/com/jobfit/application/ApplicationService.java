package com.jobfit.application;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobfit.admin.audit.AuditLog;
import com.jobfit.admin.audit.AuditLogRepository;
import com.jobfit.admin.audit.AuditLogService;
import com.jobfit.application.ApplicationStateMachine.Actor;
import com.jobfit.application.dto.ApplicationDetailResponse;
import com.jobfit.application.dto.ApplicationResponse;
import com.jobfit.application.dto.ApplyRequest;
import com.jobfit.application.dto.StatusUpdateRequest;
import com.jobfit.application.dto.TimelineEntry;
import com.jobfit.auth.Role;
import com.jobfit.auth.User;
import com.jobfit.auth.UserPrincipal;
import com.jobfit.auth.UserRepository;
import com.jobfit.common.HtmlSanitizer;
import com.jobfit.common.PageResponse;
import com.jobfit.common.PaginationUtils;
import com.jobfit.common.exception.BadRequestException;
import com.jobfit.common.exception.ConflictException;
import com.jobfit.common.exception.ForbiddenException;
import com.jobfit.common.exception.ResourceNotFoundException;
import com.jobfit.job.Job;
import com.jobfit.job.JobMatchService;
import com.jobfit.job.JobRepository;
import com.jobfit.job.JobStatus;
import com.jobfit.job.MatchResult;
import com.jobfit.notification.AfterCommit;
import com.jobfit.notification.EmailService;
import com.jobfit.notification.NotificationService;
import com.jobfit.notification.NotificationType;
import com.jobfit.resume.Resume;
import com.jobfit.resume.ResumeService;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Candidate pipeline service: applying with a resume (duplicate/expired/closed job guards and match score
 * snapshot), seeker and employer listings, the 8-state workflow, timelines, and status notifications.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ApplicationService {

    static final String ENTITY = "APPLICATION";
    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of("createdAt", "updatedAt", "matchScore", "status");
    private static final Sort SEEKER_DEFAULT_SORT = Sort.by(Sort.Direction.DESC, "createdAt");
    private static final Sort PIPELINE_DEFAULT_SORT = Sort.by(Sort.Order.desc("matchScore"), Sort.Order.asc("createdAt"));

    private final ApplicationRepository applicationRepository;
    private final JobRepository jobRepository;
    private final UserRepository userRepository;
    private final ResumeService resumeService;
    private final JobMatchService jobMatchService;
    private final ApplicationStateMachine stateMachine;
    private final ApplicationAuditRecorder auditRecorder;
    private final AuditLogService auditLogService;
    private final AuditLogRepository auditLogRepository;
    private final NotificationService notificationService;
    private final EmailService emailService;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    /**
     * Submits an application. Rejects closed, expired, deleted, or unknown jobs and duplicate applications,
     * and stores the weighted match score as an immutable snapshot.
     */
    @Transactional
    public ApplicationResponse apply(UserPrincipal principal, ApplyRequest request, String clientIp) {
        Job job = loadJob(request.jobId());
        assertJobAcceptsApplications(job);
        Resume resume = resumeService.getOwnedResume(principal, request.resumeId());
        if (applicationRepository.existsByJobIdAndSeekerId(job.getId(), principal.getId())) {
            throw new ConflictException("DUPLICATE_APPLICATION", "You have already applied to this job.");
        }

        MatchResult match = jobMatchService.calculate(job, resume.skillIds(),
                resume.getYearsOfExperience(), resume.getExpectedSalary());
        User seeker = userRepository.getReferenceById(principal.getId());
        Application saved = applicationRepository.save(Application.builder()
                .job(job)
                .seeker(seeker)
                .resume(resume)
                .coverLetter(HtmlSanitizer.sanitizePlainText(request.coverLetter()))
                .matchScore(match.score())
                .status(ApplicationStatus.SUBMITTED)
                .build());

        Map<String, Object> created = new LinkedHashMap<>();
        created.put("status", ApplicationStatus.SUBMITTED.name());
        created.put("jobId", job.getId());
        created.put("resumeId", resume.getId());
        created.put("matchScore", match.score());
        auditLogService.record(principal.getId(), ENTITY, saved.getId(), "CREATE", null, created, clientIp);

        Long employerId = job.getEmployerId();
        String title = "New application for " + job.getTitle();
        String message = principal.getFullName() + " applied with a " + match.score() + "% match score.";
        notificationService.notify(employerId, NotificationType.APPLICATION_RECEIVED, title, message,
                ENTITY, saved.getId());
        userRepository.findById(employerId).ifPresent(employer -> AfterCommit.run(() ->
                emailService.sendText(employer.getEmail(), "[JobFit] " + title, message)));

        return toResponse(saved, Actor.SEEKER);
    }

    /**
     * Calculates the match score a seeker would get for a job with a given resume (no data is saved).
     */
    @Transactional(readOnly = true)
    public MatchResult previewMatch(UserPrincipal principal, Long jobId, Long resumeId) {
        Job job = loadJob(jobId);
        Resume resume = resumeService.getOwnedResume(principal, resumeId);
        return jobMatchService.calculate(job, resume.skillIds(), resume.getYearsOfExperience(),
                resume.getExpectedSalary());
    }

    /**
     * Lists the seeker's own applications (newest first by default) with optional status filter.
     */
    @Transactional(readOnly = true)
    public PageResponse<ApplicationResponse> listMine(
            UserPrincipal principal, ApplicationStatus status, int page, int size, List<String> sort) {
        Pageable pageable = PaginationUtils.buildPageable(page, size, sort, ALLOWED_SORT_FIELDS, SEEKER_DEFAULT_SORT);
        Page<Application> result = applicationRepository.findBySeeker(principal.getId(), status, pageable);
        return PageResponse.from(result.map(app -> toResponse(app, Actor.SEEKER)));
    }

    /**
     * Applicant pipeline ranked by match score. Employers see only their own jobs (anti-IDOR); staff and
     * admins must specify a job.
     */
    @Transactional(readOnly = true)
    public PageResponse<ApplicationResponse> pipeline(
            UserPrincipal principal, Long jobId, ApplicationStatus status, int page, int size, List<String> sort) {
        Pageable pageable = PaginationUtils.buildPageable(page, size, sort, ALLOWED_SORT_FIELDS, PIPELINE_DEFAULT_SORT);
        Page<Application> result;
        if (jobId != null) {
            Job job = loadJob(jobId);
            assertEmployerAccess(principal, job);
            result = applicationRepository.findByJob(jobId, status, pageable);
        } else if (principal.getRole() == Role.EMPLOYER) {
            result = applicationRepository.findByEmployer(principal.getId(), status, pageable);
        } else {
            throw new BadRequestException("JOB_ID_REQUIRED", "Please specify a job to view its applicants.");
        }
        return PageResponse.from(result.map(app -> toResponse(app, Actor.EMPLOYER)));
    }

    /**
     * Returns application details with timeline and live match breakdown to the seeker or the job's employer.
     */
    @Transactional(readOnly = true)
    public ApplicationDetailResponse getDetail(UserPrincipal principal, Long applicationId) {
        Application application = loadApplication(applicationId);
        Actor viewer = resolveViewer(principal, application);
        Job job = jobRepository.findWithSkillsById(application.getJob().getId()).orElse(application.getJob());
        Resume resume = application.getResume();
        MatchResult match = jobMatchService.calculate(job, resume.skillIds(), resume.getYearsOfExperience(),
                resume.getExpectedSalary());
        return new ApplicationDetailResponse(toResponse(application, viewer), timeline(applicationId), match);
    }

    /**
     * Employer-driven status change validated by the state machine (illegal jumps: HTTP 409 + audit entry).
     */
    @Transactional
    public ApplicationResponse changeStatus(
            UserPrincipal principal, Long applicationId, StatusUpdateRequest request, String clientIp) {
        Application application = loadApplication(applicationId);
        assertEmployerAccess(principal, application.getJob());
        transition(application, request.status(), Actor.EMPLOYER, principal.getId(), request.note(), clientIp);
        if (request.note() != null && !request.note().isBlank()) {
            application.setEmployerNote(HtmlSanitizer.sanitizePlainText(request.note()));
        }
        application.setReviewedBy(principal.getId());
        return toResponse(applicationRepository.save(application), Actor.EMPLOYER);
    }

    /**
     * Withdraws the seeker's own application (allowed from any non-terminal state).
     */
    @Transactional
    public ApplicationResponse withdraw(UserPrincipal principal, Long applicationId, String reason, String clientIp) {
        Application application = loadApplication(applicationId);
        if (!application.getSeeker().getId().equals(principal.getId())) {
            throw new ForbiddenException("You can only withdraw your own applications.");
        }
        transition(application, ApplicationStatus.WITHDRAWN, Actor.SEEKER, principal.getId(), reason, clientIp);
        Application saved = applicationRepository.save(application);
        Long employerId = application.getJob().getEmployerId();
        notificationService.notify(employerId, NotificationType.APPLICATION_STATUS,
                "Application withdrawn",
                principal.getFullName() + " withdrew the application for " + application.getJob().getTitle() + ".",
                ENTITY, saved.getId());
        return toResponse(saved, Actor.SEEKER);
    }

    /**
     * Status change performed by another module (e.g. interview scheduling). Validates with
     * {@link Actor#SYSTEM} rights and notifies the seeker.
     */
    @Transactional
    public void transitionBySystem(
            Application application, ApplicationStatus target, Long actorId, String note, String clientIp) {
        transition(application, target, Actor.SYSTEM, actorId, note, clientIp);
        applicationRepository.save(application);
    }

    /**
     * Loads an application with job, company, seeker, and resume, or throws 404.
     */
    @Transactional(readOnly = true)
    public Application loadApplication(Long applicationId) {
        return applicationRepository.findDetailedById(applicationId)
                .orElseThrow(() -> new ResourceNotFoundException("Application", applicationId));
    }

    /**
     * Ensures the caller is the employer owning the job, or an admin/staff member (anti-IDOR, HTTP 403).
     */
    public void assertEmployerAccess(UserPrincipal principal, Job job) {
        Role role = principal.getRole();
        if (role == Role.ADMIN || role == Role.STAFF) {
            return;
        }
        if (role != Role.EMPLOYER || !principal.getId().equals(job.getEmployerId())) {
            throw new ForbiddenException("You can only manage applications for your own job postings.");
        }
    }

    private void transition(
            Application application, ApplicationStatus target, Actor actor, Long actorId, String note, String clientIp) {
        ApplicationStatus from = application.getStatus();
        try {
            stateMachine.assertTransition(from, target, actor);
        } catch (ConflictException | ForbiddenException ex) {
            auditRecorder.recordRejectedTransition(actorId, application.getId(), from, target, ex.getMessage(), clientIp);
            throw ex;
        }
        application.setStatus(target);

        Map<String, Object> after = new LinkedHashMap<>();
        after.put("status", target.name());
        String cleanNote = HtmlSanitizer.sanitizePlainText(note);
        if (cleanNote != null && !cleanNote.isBlank()) {
            after.put("note", cleanNote.length() > 500 ? cleanNote.substring(0, 500) : cleanNote);
        }
        auditLogService.record(actorId, ENTITY, application.getId(), "STATUS_CHANGE",
                Map.of("status", from.name()), after, clientIp);

        if (actor != Actor.SEEKER) {
            notifySeekerOfStatus(application, target);
        }
    }

    private void notifySeekerOfStatus(Application application, ApplicationStatus target) {
        User seeker = application.getSeeker();
        String jobTitle = application.getJob().getTitle();
        String title = "Application update: " + jobTitle;
        String message = "Your application for " + jobTitle + " at " + application.getJob().getCompany().getName()
                + " is now " + target.name().replace('_', ' ') + ".";
        notificationService.notify(seeker.getId(), NotificationType.APPLICATION_STATUS, title, message,
                ENTITY, application.getId());
        if (target != ApplicationStatus.INTERVIEW_SCHEDULED) {
            String email = seeker.getEmail();
            AfterCommit.run(() -> emailService.sendText(email, "[JobFit] " + title, message));
        }
    }

    private Actor resolveViewer(UserPrincipal principal, Application application) {
        if (application.getSeeker().getId().equals(principal.getId())) {
            return Actor.SEEKER;
        }
        assertEmployerAccess(principal, application.getJob());
        return Actor.EMPLOYER;
    }

    private Job loadJob(Long jobId) {
        Job job = jobRepository.findWithSkillsById(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Job", jobId));
        if (job.isDeleted()) {
            throw new ResourceNotFoundException("Job", jobId);
        }
        return job;
    }

    private void assertJobAcceptsApplications(Job job) {
        if (job.getStatus() != JobStatus.OPEN) {
            throw new ConflictException("JOB_NOT_OPEN", "This job is not accepting applications.");
        }
        if (job.getDeadline() != null && job.getDeadline().isBefore(LocalDate.now(clock))) {
            throw new ConflictException("JOB_EXPIRED", "The application deadline for this job has passed.");
        }
        if (job.getCompany() == null || job.getCompany().isDeleted()) {
            throw new ConflictException("JOB_NOT_OPEN", "This job is no longer available.");
        }
    }

    private List<TimelineEntry> timeline(Long applicationId) {
        Specification<AuditLog> spec = (root, query, cb) -> cb.and(
                cb.equal(root.get("entityName"), ENTITY),
                cb.equal(root.get("entityId"), applicationId),
                root.get("action").in("CREATE", "STATUS_CHANGE"));
        List<AuditLog> logs = auditLogRepository.findAll(spec, Sort.by(Sort.Direction.ASC, "createdAt", "id"));
        List<TimelineEntry> entries = new ArrayList<>();
        for (AuditLog entry : logs) {
            JsonNode before = readJson(entry.getOldData());
            JsonNode after = readJson(entry.getNewData());
            LocalDateTime at = entry.getCreatedAt() == null ? null
                    : entry.getCreatedAt().atOffset(ZoneOffset.UTC).atZoneSameInstant(clock.getZone()).toLocalDateTime();
            entries.add(new TimelineEntry(
                    entry.getAction(),
                    text(before, "status"),
                    text(after, "status"),
                    text(after, "note"),
                    entry.getActorId(),
                    at));
        }
        return entries;
    }

    private JsonNode readJson(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            JsonNode node = objectMapper.readTree(json);
            // Some drivers return a JSON column as a quoted JSON string; unwrap it once.
            return node != null && node.isTextual() ? objectMapper.readTree(node.asText()) : node;
        } catch (Exception ex) {
            log.debug("Ignoring unreadable audit JSON: {}", ex.getMessage());
            return null;
        }
    }

    private static String text(JsonNode node, String field) {
        return node == null || !node.hasNonNull(field) ? null : node.get(field).asText();
    }

    private ApplicationResponse toResponse(Application app, Actor viewer) {
        Job job = app.getJob();
        User seeker = app.getSeeker();
        Resume resume = app.getResume();
        boolean employerView = viewer != Actor.SEEKER;
        return new ApplicationResponse(
                app.getId(),
                job.getId(),
                job.getTitle(),
                job.getSlug(),
                job.getLocation(),
                job.getDeadline(),
                job.getCompany() == null ? null : job.getCompany().getId(),
                job.getCompany() == null ? null : job.getCompany().getName(),
                seeker.getId(),
                seeker.getFullName(),
                employerView ? seeker.getEmail() : null,
                resume.getId(),
                resume.getTitle(),
                resume.getFileUrl() != null && !resume.getFileUrl().isBlank(),
                app.getCoverLetter(),
                app.getMatchScore(),
                app.getStatus(),
                employerView ? app.getEmployerNote() : null,
                employerView ? app.getReviewedBy() : null,
                app.getCreatedAt(),
                app.getUpdatedAt(),
                stateMachine.allowedNext(app.getStatus(), viewer)
        );
    }
}
