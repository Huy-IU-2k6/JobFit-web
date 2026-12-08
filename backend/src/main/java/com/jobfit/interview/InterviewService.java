package com.jobfit.interview;

import com.jobfit.admin.audit.AuditLogService;
import com.jobfit.application.Application;
import com.jobfit.application.ApplicationService;
import com.jobfit.application.ApplicationStatus;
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
import com.jobfit.interview.dto.ConflictCheckResponse;
import com.jobfit.interview.dto.ConflictSlot;
import com.jobfit.interview.dto.InterviewResponse;
import com.jobfit.interview.dto.InterviewStatusRequest;
import com.jobfit.interview.dto.RescheduleInterviewRequest;
import com.jobfit.interview.dto.ScheduleInterviewRequest;
import com.jobfit.notification.AfterCommit;
import com.jobfit.notification.EmailService;
import com.jobfit.notification.NotificationService;
import com.jobfit.notification.NotificationType;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Interview scheduling: conflict-free booking, rescheduling, completion/cancellation, listings, and
 * {@code .ics} export. Booking takes a pessimistic row lock on the interviewer and candidate user rows
 * (in ascending ID order to avoid deadlocks) so two concurrent requests cannot both pass the overlap check.
 */
@Service
@RequiredArgsConstructor
public class InterviewService {

    static final String ENTITY = "INTERVIEW";
    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of("scheduledStart", "createdAt", "status");
    private static final Sort DEFAULT_SORT = Sort.by(Sort.Direction.ASC, "scheduledStart");
    private static final Pattern URL_PATTERN = Pattern.compile("^https?://[^\\s]{3,}$", Pattern.CASE_INSENSITIVE);
    private static final Pattern PHONE_PATTERN = Pattern.compile("^[+0-9][0-9 .()\\-]{5,24}$");
    private static final DateTimeFormatter DISPLAY = DateTimeFormatter.ofPattern("EEEE dd/MM/yyyy HH:mm");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private final InterviewRepository interviewRepository;
    private final InterviewConflictService conflictService;
    private final IcsGeneratorService icsGeneratorService;
    private final ApplicationService applicationService;
    private final UserRepository userRepository;
    private final NotificationService notificationService;
    private final EmailService emailService;
    private final AuditLogService auditLogService;
    private final EntityManager entityManager;
    private final Clock clock;

    /**
     * Books an interview for a shortlisted application of one of the employer's jobs.
     * Moves the application to {@code INTERVIEW_SCHEDULED}, notifies the candidate (SSE + email with .ics).
     *
     * @throws ConflictException 409 {@code INTERVIEW_CONFLICT} when the interviewer or candidate is busy
     */
    @Transactional
    public InterviewResponse schedule(UserPrincipal principal, ScheduleInterviewRequest request, String clientIp) {
        Application application = applicationService.loadApplication(request.applicationId());
        assertInterviewerOwnsJob(principal, application);
        conflictService.validateApplicationStatus(application.getStatus());
        conflictService.validateTimeWindow(request.scheduledStart(), request.scheduledEnd(), now());
        String location = validateLocation(request.mode(), request.locationOrLink());

        Long seekerId = application.getSeeker().getId();
        lockParticipants(principal.getId(), seekerId);
        conflictService.assertNoConflict(principal.getId(), seekerId,
                request.scheduledStart(), request.scheduledEnd(), null);

        Interview saved = interviewRepository.saveAndFlush(Interview.builder()
                .application(application)
                .interviewerId(principal.getId())
                .scheduledStart(request.scheduledStart())
                .scheduledEnd(request.scheduledEnd())
                .mode(request.mode())
                .locationOrLink(location)
                .status(InterviewStatus.SCHEDULED)
                .reminderSent(false)
                .build());

        if (application.getStatus() == ApplicationStatus.SHORTLISTED) {
            applicationService.transitionBySystem(application, ApplicationStatus.INTERVIEW_SCHEDULED,
                    principal.getId(), "Interview booked for " + saved.getScheduledStart().format(DISPLAY), clientIp);
        }
        auditLogService.record(principal.getId(), ENTITY, saved.getId(), "CREATE", null, snapshot(saved), clientIp);

        String jobTitle = application.getJob().getTitle();
        notifyCandidate(saved, NotificationType.INTERVIEW_SCHEDULED, "Interview scheduled: " + jobTitle,
                "Your interview for " + jobTitle + " is on " + describeSlot(saved) + " (" + saved.getMode() + ").",
                false);
        return toResponse(saved, true);
    }

    /**
     * Live availability check used by the scheduler UI before submitting.
     */
    @Transactional(readOnly = true)
    public ConflictCheckResponse checkAvailability(
            UserPrincipal principal, Long applicationId, LocalDateTime start, LocalDateTime end, Long excludeInterviewId) {
        Application application = applicationService.loadApplication(applicationId);
        assertInterviewerOwnsJob(principal, application);
        if (start == null || end == null || !end.isAfter(start)) {
            throw new BadRequestException("INVALID_INTERVIEW_TIME", "End time must be after start time.");
        }
        List<ConflictSlot> conflicts = conflictService.findConflicts(principal.getId(),
                application.getSeeker().getId(), start, end, excludeInterviewId);
        return new ConflictCheckResponse(conflicts.isEmpty(), conflicts);
    }

    /**
     * Moves a scheduled interview to a new conflict-free slot and resends the calendar invite.
     */
    @Transactional
    public InterviewResponse reschedule(
            UserPrincipal principal, Long interviewId, RescheduleInterviewRequest request, String clientIp) {
        Interview interview = loadOwnedByInterviewer(principal, interviewId);
        if (interview.getStatus() != InterviewStatus.SCHEDULED) {
            throw new ConflictException("INTERVIEW_NOT_SCHEDULED", "Only scheduled interviews can be rescheduled.");
        }
        conflictService.validateTimeWindow(request.scheduledStart(), request.scheduledEnd(), now());
        InterviewMode mode = request.mode() == null ? interview.getMode() : request.mode();
        String location = validateLocation(mode,
                request.locationOrLink() == null ? interview.getLocationOrLink() : request.locationOrLink());

        Long seekerId = interview.getApplication().getSeeker().getId();
        lockParticipants(interview.getInterviewerId(), seekerId);
        conflictService.assertNoConflict(interview.getInterviewerId(), seekerId,
                request.scheduledStart(), request.scheduledEnd(), interview.getId());

        Map<String, Object> before = snapshot(interview);
        interview.setScheduledStart(request.scheduledStart());
        interview.setScheduledEnd(request.scheduledEnd());
        interview.setMode(mode);
        interview.setLocationOrLink(location);
        interview.setReminderSent(false);
        Interview saved = interviewRepository.saveAndFlush(interview);
        auditLogService.record(principal.getId(), ENTITY, saved.getId(), "RESCHEDULE", before, snapshot(saved), clientIp);

        String jobTitle = saved.getApplication().getJob().getTitle();
        notifyCandidate(saved, NotificationType.INTERVIEW_SCHEDULED, "Interview rescheduled: " + jobTitle,
                "Your interview for " + jobTitle + " has moved to " + describeSlot(saved) + ".", false);
        return toResponse(saved, true);
    }

    /**
     * Completes, cancels, or marks an interview as no-show. Cancelling the last scheduled interview moves
     * the application back to {@code SHORTLISTED} so it can be rebooked.
     */
    @Transactional
    public InterviewResponse updateStatus(
            UserPrincipal principal, Long interviewId, InterviewStatusRequest request, String clientIp) {
        Interview interview = loadOwnedByInterviewer(principal, interviewId);
        InterviewStatus target = request.status();
        if (interview.getStatus() != InterviewStatus.SCHEDULED) {
            throw new ConflictException("INTERVIEW_NOT_SCHEDULED",
                    "This interview is already " + interview.getStatus() + ".");
        }
        if (target == InterviewStatus.SCHEDULED) {
            throw new BadRequestException("INVALID_INTERVIEW_STATUS", "Use reschedule to change the interview time.");
        }
        if ((target == InterviewStatus.COMPLETED || target == InterviewStatus.NO_SHOW)
                && interview.getScheduledStart().isAfter(now())) {
            throw new ConflictException("INTERVIEW_NOT_STARTED",
                    "An interview can only be marked " + target + " after it has started.");
        }
        if (target != InterviewStatus.COMPLETED && request.score() != null) {
            throw new BadRequestException("INVALID_INTERVIEW_SCORE", "A score can only be given to completed interviews.");
        }

        Map<String, Object> before = snapshot(interview);
        interview.setStatus(target);
        if (target == InterviewStatus.COMPLETED) {
            interview.setScore(request.score());
        }
        if (request.feedback() != null) {
            interview.setFeedback(HtmlSanitizer.sanitizePlainText(request.feedback()));
        }
        Interview saved = interviewRepository.saveAndFlush(interview);
        auditLogService.record(principal.getId(), ENTITY, saved.getId(), "STATUS_CHANGE", before, snapshot(saved), clientIp);

        Application application = saved.getApplication();
        if (target == InterviewStatus.CANCELLED) {
            boolean noneLeft = interviewRepository.countByApplicationIdAndStatus(
                    application.getId(), InterviewStatus.SCHEDULED) == 0;
            if (noneLeft && application.getStatus() == ApplicationStatus.INTERVIEW_SCHEDULED) {
                applicationService.transitionBySystem(application, ApplicationStatus.SHORTLISTED, principal.getId(),
                        "Interview cancelled", clientIp);
            }
            String jobTitle = application.getJob().getTitle();
            notifyCandidate(saved, NotificationType.INTERVIEW_SCHEDULED, "Interview cancelled: " + jobTitle,
                    "Your interview for " + jobTitle + " on " + describeSlot(saved) + " was cancelled.", true);
        }
        return toResponse(saved, true);
    }

    /**
     * Lists interviews for the caller: candidates see their own, employers see the ones they conduct.
     *
     * @param upcomingOnly when {@code true}, only interviews starting from now are returned
     */
    @Transactional(readOnly = true)
    public PageResponse<InterviewResponse> listMine(
            UserPrincipal principal, InterviewStatus status, boolean upcomingOnly, int page, int size, List<String> sort) {
        Pageable pageable = PaginationUtils.buildPageable(page, size, sort, ALLOWED_SORT_FIELDS, DEFAULT_SORT);
        LocalDateTime from = upcomingOnly ? now() : null;
        Page<Interview> result;
        boolean employerView;
        if (principal.getRole() == Role.JOB_SEEKER) {
            result = interviewRepository.findForSeeker(principal.getId(), status, from, pageable);
            employerView = false;
        } else {
            result = interviewRepository.findForInterviewer(principal.getId(), status, from, pageable);
            employerView = true;
        }
        return PageResponse.from(result.map(interview -> toResponse(interview, employerView)));
    }

    /**
     * Lists every interview round of one application (candidate owner or job employer).
     */
    @Transactional(readOnly = true)
    public List<InterviewResponse> listForApplication(UserPrincipal principal, Long applicationId) {
        Application application = applicationService.loadApplication(applicationId);
        boolean employerView = assertCanView(principal, application);
        return interviewRepository.findByApplicationId(applicationId).stream()
                .map(interview -> toResponse(interview, employerView))
                .toList();
    }

    @Transactional(readOnly = true)
    public InterviewResponse get(UserPrincipal principal, Long interviewId) {
        Interview interview = loadDetailed(interviewId);
        boolean employerView = assertCanView(principal, interview.getApplication());
        return toResponse(interview, employerView);
    }

    /**
     * Generates the RFC 5545 calendar file for an interview visible to the caller.
     */
    @Transactional(readOnly = true)
    public String exportIcs(UserPrincipal principal, Long interviewId) {
        Interview interview = loadDetailed(interviewId);
        assertCanView(principal, interview.getApplication());
        return icsGeneratorService.generate(toIcsEvent(interview));
    }

    /**
     * Builds calendar event data shared by the .ics endpoint, invitation emails, and reminders.
     */
    IcsGeneratorService.IcsEvent toIcsEvent(Interview interview) {
        Application application = interview.getApplication();
        User seeker = application.getSeeker();
        User interviewer = userRepository.findById(interview.getInterviewerId()).orElse(null);
        String company = application.getJob().getCompany().getName();
        String summary = "Interview: " + application.getJob().getTitle() + " - " + company;
        String description = "JobFit interview for " + application.getJob().getTitle() + " at " + company
                + "\nCandidate: " + seeker.getFullName()
                + "\nMode: " + interview.getMode()
                + "\nWhere: " + interview.getLocationOrLink();
        return new IcsGeneratorService.IcsEvent(
                interview.getId(),
                interview.getScheduledStart(),
                interview.getScheduledEnd(),
                summary,
                description,
                interview.getLocationOrLink(),
                interviewer == null ? company : interviewer.getFullName(),
                interviewer == null ? null : interviewer.getEmail(),
                seeker.getFullName(),
                seeker.getEmail(),
                interview.getUpdatedAt() == null ? LocalDateTime.now(clock) : interview.getUpdatedAt(),
                interview.getStatus() == InterviewStatus.CANCELLED
        );
    }

    String describeSlot(Interview interview) {
        return interview.getScheduledStart().format(DISPLAY) + "-" + interview.getScheduledEnd().format(TIME);
    }

    private void notifyCandidate(
            Interview interview, NotificationType type, String title, String message, boolean cancelled) {
        User seeker = interview.getApplication().getSeeker();
        notificationService.notify(seeker.getId(), type, title, message, ENTITY, interview.getId());
        IcsGeneratorService.IcsEvent event = toIcsEvent(interview);
        if (cancelled != event.cancelled()) {
            event = new IcsGeneratorService.IcsEvent(event.interviewId(), event.start(), event.end(), event.summary(),
                    event.description(), event.location(), event.organizerName(), event.organizerEmail(),
                    event.attendeeName(), event.attendeeEmail(), event.lastModified(), cancelled);
        }
        String ics = icsGeneratorService.generate(event);
        String email = seeker.getEmail();
        String fileName = "interview-" + interview.getId() + ".ics";
        AfterCommit.run(() -> emailService.sendWithCalendar(email, "[JobFit] " + title,
                message + "\n\nThe calendar invite is attached.", fileName, ics));
    }

    private void lockParticipants(Long interviewerId, Long seekerId) {
        Long first = Math.min(interviewerId, seekerId);
        Long second = Math.max(interviewerId, seekerId);
        entityManager.find(User.class, first, LockModeType.PESSIMISTIC_WRITE);
        if (!first.equals(second)) {
            entityManager.find(User.class, second, LockModeType.PESSIMISTIC_WRITE);
        }
    }

    private void assertInterviewerOwnsJob(UserPrincipal principal, Application application) {
        if (principal.getRole() != Role.EMPLOYER || !principal.getId().equals(application.getJob().getEmployerId())) {
            throw new ForbiddenException("Only the employer who owns this job can schedule its interviews.");
        }
    }

    private Interview loadOwnedByInterviewer(UserPrincipal principal, Long interviewId) {
        Interview interview = loadDetailed(interviewId);
        if (!interview.getInterviewerId().equals(principal.getId())) {
            throw new ForbiddenException("You can only manage interviews you conduct.");
        }
        return interview;
    }

    private Interview loadDetailed(Long interviewId) {
        return interviewRepository.findDetailedById(interviewId)
                .orElseThrow(() -> new ResourceNotFoundException("Interview", interviewId));
    }

    /**
     * @return {@code true} for an employer-side viewer, {@code false} for the candidate
     */
    private boolean assertCanView(UserPrincipal principal, Application application) {
        if (application.getSeeker().getId().equals(principal.getId())) {
            return false;
        }
        applicationService.assertEmployerAccess(principal, application.getJob());
        return true;
    }

    static String validateLocation(InterviewMode mode, String raw) {
        String value = HtmlSanitizer.sanitizePlainText(raw);
        if (value == null || value.isBlank()) {
            throw new BadRequestException("LOCATION_REQUIRED", "Location, meeting link, or phone number is required.");
        }
        if (value.length() > 500) {
            throw new BadRequestException("LOCATION_TOO_LONG", "Location or link must be at most 500 characters.");
        }
        if (mode == InterviewMode.ONLINE && !URL_PATTERN.matcher(value).matches()) {
            throw new BadRequestException("INVALID_MEETING_LINK",
                    "Online interviews need a meeting link starting with http:// or https://.");
        }
        if (mode == InterviewMode.PHONE && !PHONE_PATTERN.matcher(value).matches()) {
            throw new BadRequestException("INVALID_PHONE", "Phone interviews need a valid phone number.");
        }
        return value;
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    private static Map<String, Object> snapshot(Interview interview) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("applicationId", interview.getApplication().getId());
        data.put("scheduledStart", interview.getScheduledStart().toString());
        data.put("scheduledEnd", interview.getScheduledEnd().toString());
        data.put("mode", interview.getMode().name());
        data.put("status", interview.getStatus().name());
        data.put("score", interview.getScore());
        return data;
    }

    private InterviewResponse toResponse(Interview interview, boolean employerView) {
        Application application = interview.getApplication();
        return new InterviewResponse(
                interview.getId(),
                application.getId(),
                application.getStatus(),
                application.getJob().getId(),
                application.getJob().getTitle(),
                application.getJob().getCompany().getName(),
                application.getSeeker().getId(),
                application.getSeeker().getFullName(),
                interview.getInterviewerId(),
                interview.getScheduledStart(),
                interview.getScheduledEnd(),
                interview.getMode(),
                interview.getLocationOrLink(),
                interview.getStatus(),
                interview.isReminderSent(),
                employerView ? interview.getScore() : null,
                employerView ? interview.getFeedback() : null,
                interview.getCreatedAt(),
                interview.getUpdatedAt()
        );
    }
}
