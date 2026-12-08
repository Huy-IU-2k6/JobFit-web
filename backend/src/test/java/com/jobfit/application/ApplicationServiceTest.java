package com.jobfit.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobfit.admin.audit.AuditLogRepository;
import com.jobfit.admin.audit.AuditLogService;
import com.jobfit.application.dto.ApplicationResponse;
import com.jobfit.application.dto.ApplyRequest;
import com.jobfit.application.dto.StatusUpdateRequest;
import com.jobfit.auth.Role;
import com.jobfit.auth.User;
import com.jobfit.auth.UserPrincipal;
import com.jobfit.auth.UserRepository;
import com.jobfit.common.exception.ConflictException;
import com.jobfit.common.exception.ForbiddenException;
import com.jobfit.company.Company;
import com.jobfit.job.Job;
import com.jobfit.job.JobMatchService;
import com.jobfit.job.JobRepository;
import com.jobfit.job.JobStatus;
import com.jobfit.notification.EmailService;
import com.jobfit.notification.NotificationService;
import com.jobfit.notification.NotificationType;
import com.jobfit.resume.Resume;
import com.jobfit.resume.ResumeService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

/**
 * Unit tests for applying, duplicate/closed/expired guards, and the state-machine driven status workflow.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ApplicationServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-08T03:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"));

    @Mock private ApplicationRepository applicationRepository;
    @Mock private JobRepository jobRepository;
    @Mock private UserRepository userRepository;
    @Mock private ResumeService resumeService;
    @Mock private ApplicationAuditRecorder auditRecorder;
    @Mock private AuditLogService auditLogService;
    @Mock private AuditLogRepository auditLogRepository;
    @Mock private NotificationService notificationService;
    @Mock private EmailService emailService;

    private ApplicationService service;
    private UserPrincipal seeker;
    private UserPrincipal employer;
    private User seekerUser;
    private Job job;
    private Resume resume;

    @BeforeEach
    void setUp() {
        service = new ApplicationService(applicationRepository, jobRepository, userRepository, resumeService,
                new JobMatchService(), new ApplicationStateMachine(), auditRecorder, auditLogService,
                auditLogRepository, notificationService, emailService, new ObjectMapper(), CLOCK);

        seekerUser = User.builder().id(4L).email("seeker@jobfit.vn").fullName("Le Quoc Bao")
                .passwordHash("x").role(Role.JOB_SEEKER).build();
        User employerUser = User.builder().id(3L).email("hr@techviet.vn").fullName("HR TechViet")
                .passwordHash("x").role(Role.EMPLOYER).build();
        seeker = UserPrincipal.from(seekerUser);
        employer = UserPrincipal.from(employerUser);

        Company company = Company.builder().id(1L).employerId(3L).name("TechViet Solutions").build();
        job = Job.builder().id(10L).company(company).title("Java Engineer").slug("java-engineer")
                .status(JobStatus.OPEN).deadline(LocalDate.of(2026, 12, 31)).minExperienceYears(0)
                .salaryMax(new BigDecimal("2000")).location("HCMC").build();
        resume = Resume.builder().id(1L).seekerId(4L).title("My CV").yearsOfExperience(3).build();

        when(jobRepository.findWithSkillsById(10L)).thenReturn(Optional.of(job));
        when(resumeService.getOwnedResume(seeker, 1L)).thenReturn(resume);
        when(userRepository.getReferenceById(4L)).thenReturn(seekerUser);
        when(applicationRepository.save(any(Application.class))).thenAnswer(inv -> {
            Application app = inv.getArgument(0);
            if (app.getId() == null) {
                app.setId(100L);
            }
            return app;
        });
    }

    @Test
    @DisplayName("Applying stores the match score snapshot and notifies the employer")
    void applySuccess() {
        ApplicationResponse response = service.apply(seeker, new ApplyRequest(10L, 1L, "<b>Hi</b> team"), "1.1.1.1");

        assertThat(response.status()).isEqualTo(ApplicationStatus.SUBMITTED);
        assertThat(response.matchScore()).isEqualByComparingTo("100.00");
        assertThat(response.coverLetter()).isEqualTo("Hi team");
        assertThat(response.employerNote()).isNull();
        assertThat(response.allowedNextStatuses()).containsExactly(ApplicationStatus.WITHDRAWN);
        verify(notificationService).notify(eq(3L), eq(NotificationType.APPLICATION_RECEIVED), anyString(), anyString(),
                eq("APPLICATION"), eq(100L));
        verify(auditLogService).record(eq(4L), eq("APPLICATION"), eq(100L), eq("CREATE"), isNull(), any(), eq("1.1.1.1"));
    }

    @Test
    @DisplayName("Duplicate application returns 409 DUPLICATE_APPLICATION")
    void duplicateApplication() {
        when(applicationRepository.existsByJobIdAndSeekerId(10L, 4L)).thenReturn(true);

        assertThatThrownBy(() -> service.apply(seeker, new ApplyRequest(10L, 1L, null), "ip"))
                .isInstanceOf(ConflictException.class)
                .hasFieldOrPropertyWithValue("errorCode", "DUPLICATE_APPLICATION");
        verify(applicationRepository, never()).save(any());
    }

    @Test
    @DisplayName("Jobs that are not OPEN or past their deadline reject applications with 409")
    void closedOrExpiredJob() {
        job.setStatus(JobStatus.CLOSED);
        assertThatThrownBy(() -> service.apply(seeker, new ApplyRequest(10L, 1L, null), "ip"))
                .hasFieldOrPropertyWithValue("errorCode", "JOB_NOT_OPEN");

        job.setStatus(JobStatus.OPEN);
        job.setDeadline(LocalDate.of(2026, 12, 7));
        assertThatThrownBy(() -> service.apply(seeker, new ApplyRequest(10L, 1L, null), "ip"))
                .hasFieldOrPropertyWithValue("errorCode", "JOB_EXPIRED");
    }

    private Application existing(ApplicationStatus status) {
        Application app = Application.builder().id(100L).job(job).seeker(seekerUser).resume(resume)
                .matchScore(new BigDecimal("80.00")).status(status).build();
        when(applicationRepository.findDetailedById(100L)).thenReturn(Optional.of(app));
        return app;
    }

    @Test
    @DisplayName("Employer moves SUBMITTED -> REVIEWING; seeker is notified and audit is recorded")
    void employerAdvancesStatus() {
        existing(ApplicationStatus.SUBMITTED);

        ApplicationResponse response = service.changeStatus(employer, 100L,
                new StatusUpdateRequest(ApplicationStatus.REVIEWING, "Looks good"), "ip");

        assertThat(response.status()).isEqualTo(ApplicationStatus.REVIEWING);
        assertThat(response.employerNote()).isEqualTo("Looks good");
        assertThat(response.reviewedBy()).isEqualTo(3L);
        verify(notificationService).notify(eq(4L), eq(NotificationType.APPLICATION_STATUS), anyString(), anyString(),
                eq("APPLICATION"), eq(100L));
        verify(auditLogService).record(eq(3L), eq("APPLICATION"), eq(100L), eq("STATUS_CHANGE"), any(), any(), eq("ip"));
    }

    @Test
    @DisplayName("Illegal jump SUBMITTED -> HIRED returns 409 and is audited in a separate transaction")
    void illegalJumpIsAudited() {
        Application app = existing(ApplicationStatus.SUBMITTED);

        assertThatThrownBy(() -> service.changeStatus(employer, 100L,
                new StatusUpdateRequest(ApplicationStatus.HIRED, null), "ip"))
                .isInstanceOf(ConflictException.class)
                .hasFieldOrPropertyWithValue("errorCode", "INVALID_STATUS_TRANSITION");

        assertThat(app.getStatus()).isEqualTo(ApplicationStatus.SUBMITTED);
        verify(auditRecorder).recordRejectedTransition(eq(3L), eq(100L), eq(ApplicationStatus.SUBMITTED),
                eq(ApplicationStatus.HIRED), anyString(), eq("ip"));
        verify(notificationService, never()).notify(any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("Another employer cannot change the application (anti-IDOR 403)")
    void otherEmployerForbidden() {
        existing(ApplicationStatus.SUBMITTED);
        UserPrincipal otherEmployer = UserPrincipal.from(User.builder().id(99L).email("x@y.vn").fullName("X")
                .passwordHash("x").role(Role.EMPLOYER).build());

        assertThatThrownBy(() -> service.changeStatus(otherEmployer, 100L,
                new StatusUpdateRequest(ApplicationStatus.REVIEWING, null), "ip"))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    @DisplayName("Seeker withdraws their own application; employer is notified")
    void seekerWithdraws() {
        existing(ApplicationStatus.SHORTLISTED);

        ApplicationResponse response = service.withdraw(seeker, 100L, "Accepted another offer", "ip");

        assertThat(response.status()).isEqualTo(ApplicationStatus.WITHDRAWN);
        ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);
        verify(notificationService).notify(eq(3L), eq(NotificationType.APPLICATION_STATUS), anyString(),
                message.capture(), eq("APPLICATION"), eq(100L));
        assertThat(message.getValue()).contains("withdrew");
    }

    @Test
    @DisplayName("A seeker cannot withdraw someone else's application")
    void cannotWithdrawOthers() {
        existing(ApplicationStatus.SUBMITTED);
        UserPrincipal otherSeeker = UserPrincipal.from(User.builder().id(50L).email("a@b.vn").fullName("A")
                .passwordHash("x").role(Role.JOB_SEEKER).build());

        assertThatThrownBy(() -> service.withdraw(otherSeeker, 100L, null, "ip"))
                .isInstanceOf(ForbiddenException.class);
    }
}
