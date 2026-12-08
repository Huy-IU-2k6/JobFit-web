package com.jobfit.interview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jobfit.admin.audit.AuditLogService;
import com.jobfit.application.Application;
import com.jobfit.application.ApplicationService;
import com.jobfit.application.ApplicationStatus;
import com.jobfit.auth.Role;
import com.jobfit.auth.User;
import com.jobfit.auth.UserPrincipal;
import com.jobfit.auth.UserRepository;
import com.jobfit.common.exception.BadRequestException;
import com.jobfit.common.exception.ConflictException;
import com.jobfit.common.exception.ForbiddenException;
import com.jobfit.company.Company;
import com.jobfit.interview.dto.InterviewResponse;
import com.jobfit.interview.dto.InterviewStatusRequest;
import com.jobfit.interview.dto.ScheduleInterviewRequest;
import com.jobfit.job.Job;
import com.jobfit.notification.EmailService;
import com.jobfit.notification.NotificationService;
import com.jobfit.notification.NotificationType;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

/**
 * Unit tests for interview booking: ownership, shortlisted guard, 409 overlap, workflow sync, cancellation.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class InterviewServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-08T03:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"));
    private static final LocalDateTime TOMORROW_14 = LocalDateTime.of(2026, 12, 9, 14, 0);

    @Mock private InterviewRepository interviewRepository;
    @Mock private ApplicationService applicationService;
    @Mock private UserRepository userRepository;
    @Mock private NotificationService notificationService;
    @Mock private EmailService emailService;
    @Mock private AuditLogService auditLogService;
    @Mock private EntityManager entityManager;

    private InterviewService service;
    private UserPrincipal employer;
    private Application application;

    @BeforeEach
    void setUp() {
        service = new InterviewService(interviewRepository, new InterviewConflictService(interviewRepository),
                new IcsGeneratorService(CLOCK), applicationService, userRepository, notificationService, emailService,
                auditLogService, entityManager, CLOCK);
        User employerUser = User.builder().id(3L).email("hr@techviet.vn").fullName("HR TechViet")
                .passwordHash("x").role(Role.EMPLOYER).build();
        employer = UserPrincipal.from(employerUser);
        User seeker = User.builder().id(21L).email("candidate@jobfit.vn").fullName("Candidate")
                .passwordHash("x").role(Role.JOB_SEEKER).build();
        Company company = Company.builder().id(1L).employerId(3L).name("TechViet Solutions").build();
        Job job = Job.builder().id(10L).company(company).title("Java Engineer").build();
        application = Application.builder().id(100L).job(job).seeker(seeker).status(ApplicationStatus.SHORTLISTED).build();

        when(applicationService.loadApplication(100L)).thenReturn(application);
        when(userRepository.findById(3L)).thenReturn(Optional.of(employerUser));
        when(interviewRepository.findInterviewerConflicts(any(), any(), any(), any())).thenReturn(List.of());
        when(interviewRepository.findSeekerConflicts(any(), any(), any(), any())).thenReturn(List.of());
        when(interviewRepository.saveAndFlush(any(Interview.class))).thenAnswer(inv -> {
            Interview interview = inv.getArgument(0);
            if (interview.getId() == null) {
                interview.setId(55L);
            }
            return interview;
        });
    }

    private ScheduleInterviewRequest request(LocalDateTime start) {
        return new ScheduleInterviewRequest(100L, start, start.plusHours(1), InterviewMode.ONLINE,
                "https://meet.google.com/jobfit-demo");
    }

    @Test
    @DisplayName("Booking a free slot moves the application to INTERVIEW_SCHEDULED and notifies the candidate")
    void scheduleSuccess() {
        InterviewResponse response = service.schedule(employer, request(TOMORROW_14), "ip");

        assertThat(response.id()).isEqualTo(55L);
        assertThat(response.status()).isEqualTo(InterviewStatus.SCHEDULED);
        verify(applicationService).transitionBySystem(eq(application), eq(ApplicationStatus.INTERVIEW_SCHEDULED),
                eq(3L), anyString(), eq("ip"));
        verify(notificationService).notify(eq(21L), eq(NotificationType.INTERVIEW_SCHEDULED), anyString(),
                anyString(), eq("INTERVIEW"), eq(55L));
    }

    @Test
    @DisplayName("Overlapping the pre-seeded 14:00-15:00 slot returns 409 and nothing is saved")
    void conflictReturns409() {
        Interview busy = Interview.builder().id(1L).interviewerId(3L)
                .scheduledStart(TOMORROW_14).scheduledEnd(TOMORROW_14.plusHours(1)).build();
        when(interviewRepository.findInterviewerConflicts(eq(3L), any(), any(), any())).thenReturn(List.of(busy));

        assertThatThrownBy(() -> service.schedule(employer, request(TOMORROW_14.plusMinutes(30)), "ip"))
                .isInstanceOf(ConflictException.class)
                .hasFieldOrPropertyWithValue("errorCode", "INTERVIEW_CONFLICT");
        verify(interviewRepository, never()).saveAndFlush(any());
        verify(applicationService, never()).transitionBySystem(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("Applications that are not shortlisted cannot be scheduled (409)")
    void notShortlisted() {
        application.setStatus(ApplicationStatus.REVIEWING);

        assertThatThrownBy(() -> service.schedule(employer, request(TOMORROW_14), "ip"))
                .hasFieldOrPropertyWithValue("errorCode", "APPLICATION_NOT_SHORTLISTED");
    }

    @Test
    @DisplayName("Only the employer owning the job can schedule (403)")
    void otherEmployerForbidden() {
        UserPrincipal other = UserPrincipal.from(User.builder().id(77L).email("o@x.vn").fullName("O")
                .passwordHash("x").role(Role.EMPLOYER).build());

        assertThatThrownBy(() -> service.schedule(other, request(TOMORROW_14), "ip"))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    @DisplayName("Online interviews require an http(s) meeting link; phone interviews a phone number")
    void validatesLocation() {
        assertThatThrownBy(() -> InterviewService.validateLocation(InterviewMode.ONLINE, "javascript:alert(1)"))
                .isInstanceOf(BadRequestException.class)
                .hasFieldOrPropertyWithValue("errorCode", "INVALID_MEETING_LINK");
        assertThatThrownBy(() -> InterviewService.validateLocation(InterviewMode.PHONE, "call me"))
                .hasFieldOrPropertyWithValue("errorCode", "INVALID_PHONE");
        assertThat(InterviewService.validateLocation(InterviewMode.PHONE, "+84-28-3820-9900")).isEqualTo("+84-28-3820-9900");
        assertThat(InterviewService.validateLocation(InterviewMode.ONSITE, "123 Nguyen Hue, Dist 1"))
                .isEqualTo("123 Nguyen Hue, Dist 1");
    }

    @Test
    @DisplayName("Cancelling the last scheduled interview returns the application to SHORTLISTED")
    void cancelReturnsToShortlisted() {
        application.setStatus(ApplicationStatus.INTERVIEW_SCHEDULED);
        Interview interview = Interview.builder().id(55L).application(application).interviewerId(3L)
                .scheduledStart(TOMORROW_14).scheduledEnd(TOMORROW_14.plusHours(1)).mode(InterviewMode.ONLINE)
                .locationOrLink("https://meet.google.com/x").status(InterviewStatus.SCHEDULED).build();
        when(interviewRepository.findDetailedById(55L)).thenReturn(Optional.of(interview));
        when(interviewRepository.countByApplicationIdAndStatus(100L, InterviewStatus.SCHEDULED)).thenReturn(0L);

        InterviewResponse response = service.updateStatus(employer, 55L,
                new InterviewStatusRequest(InterviewStatus.CANCELLED, null, "Candidate asked to move"), "ip");

        assertThat(response.status()).isEqualTo(InterviewStatus.CANCELLED);
        verify(applicationService).transitionBySystem(eq(application), eq(ApplicationStatus.SHORTLISTED),
                eq(3L), anyString(), eq("ip"));
    }

    @Test
    @DisplayName("An interview cannot be marked COMPLETED before it starts")
    void cannotCompleteFutureInterview() {
        Interview interview = Interview.builder().id(55L).application(application).interviewerId(3L)
                .scheduledStart(TOMORROW_14).scheduledEnd(TOMORROW_14.plusHours(1)).mode(InterviewMode.ONLINE)
                .locationOrLink("https://meet.google.com/x").status(InterviewStatus.SCHEDULED).build();
        when(interviewRepository.findDetailedById(55L)).thenReturn(Optional.of(interview));

        assertThatThrownBy(() -> service.updateStatus(employer, 55L,
                new InterviewStatusRequest(InterviewStatus.COMPLETED, null, null), "ip"))
                .hasFieldOrPropertyWithValue("errorCode", "INTERVIEW_NOT_STARTED");
    }
}
