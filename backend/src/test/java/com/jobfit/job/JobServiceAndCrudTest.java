package com.jobfit.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobfit.admin.audit.AuditLogService;
import com.jobfit.application.ApplicationRepository;
import com.jobfit.auth.Role;
import com.jobfit.auth.User;
import com.jobfit.auth.UserPrincipal;
import com.jobfit.auth.UserRepository;
import com.jobfit.common.exception.BadRequestException;
import com.jobfit.common.exception.ConflictException;
import com.jobfit.common.exception.ForbiddenException;
import com.jobfit.company.Company;
import com.jobfit.company.CompanyRepository;
import com.jobfit.company.CompanyVerificationStatus;
import com.jobfit.job.dto.JobResponse;
import com.jobfit.job.dto.JobUpsertRequest;
import com.jobfit.notification.EmailService;
import com.jobfit.notification.NotificationService;
import com.jobfit.notification.NotificationType;
import com.jobfit.resume.Resume;
import com.jobfit.resume.ResumeRepository;
import com.jobfit.resume.ResumeSkill;
import com.jobfit.skill.Skill;
import com.jobfit.skill.SkillCategory;
import com.jobfit.skill.SkillRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class JobServiceAndCrudTest {

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-12-09T08:00:00Z"), ZoneOffset.UTC);

    @Mock
    private JobRepository jobRepository;
    @Mock
    private CompanyRepository companyRepository;
    @Mock
    private SkillRepository skillRepository;
    @Mock
    private SavedJobRepository savedJobRepository;
    @Mock
    private SavedSearchRepository savedSearchRepository;
    @Mock
    private ResumeRepository resumeRepository;
    @Mock
    private ApplicationRepository applicationRepository;
    @Mock
    private NotificationService notificationService;
    @Mock
    private UserRepository userRepository;
    @Mock
    private EmailService emailService;
    @Mock
    private AuditLogService auditLogService;

    private JobCrudService jobCrudService;
    private JobService jobService;
    private SavedJobService savedJobService;
    private SavedSearchService savedSearchService;

    @BeforeEach
    void setUp() {
        jobCrudService = new JobCrudService(jobRepository, companyRepository, skillRepository, auditLogService);
        jobService = new JobService(
                jobRepository,
                savedJobRepository,
                resumeRepository,
                applicationRepository,
                new JobMatchService(),
                new TfIdfSimilarityService(),
                new JobSearchMatcher(),
                notificationService,
                userRepository,
                emailService,
                auditLogService,
                FIXED_CLOCK
        );
        savedJobService = new SavedJobService(savedJobRepository, jobRepository, FIXED_CLOCK);
        savedSearchService = new SavedSearchService(savedSearchRepository, new ObjectMapper(), FIXED_CLOCK);
    }

    @Test
    void createJobRejectsInvalidSalaryRange() {
        JobUpsertRequest req = new JobUpsertRequest(
                1L, "Backend Dev", null, "Build APIs", "FULL_TIME", "HYBRID",
                BigDecimal.valueOf(3000), BigDecimal.valueOf(2000), 2,
                "Ho Chi Minh City", LocalDate.of(2027, 1, 15), null
        );

        assertThatThrownBy(() -> jobCrudService.createJob(req, principal(10L, Role.EMPLOYER), "127.0.0.1"))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void moderateJobApprovesPendingJobAndNotifiesEmployer() {
        Company company = Company.builder()
                .id(1L).employerId(10L).name("TechViet")
                .verificationStatus(CompanyVerificationStatus.VERIFIED).build();
        Job job = Job.builder()
                .id(42L).company(company).title("Senior Java Engineer")
                .status(JobStatus.PENDING).deadline(LocalDate.of(2027, 1, 30))
                .skills(new ArrayList<>()).build();

        when(jobRepository.findActiveDetailedById(42L)).thenReturn(Optional.of(job));
        when(jobRepository.save(any(Job.class))).thenAnswer(inv -> inv.getArgument(0));

        JobResponse moderated = jobService.moderateJob(42L, "APPROVE", null, 2L, "127.0.0.1");

        assertThat(moderated.status()).isEqualTo(JobStatus.OPEN);
        verify(notificationService).notify(
                eq(10L),
                eq(NotificationType.JOB_APPROVED),
                eq("Job Approved"),
                any(),
                eq("JOB"),
                eq(42L)
        );
        verify(auditLogService).record(eq(2L), eq("JOB"), eq(42L), eq("MODERATE_APPROVE"), any(), any(), eq("127.0.0.1"));
    }

    @Test
    void submitForApprovalRejectsAlreadyOpenJob() {
        Company company = Company.builder().id(1L).employerId(10L).name("TechViet").build();
        Job job = Job.builder().id(42L).company(company).title("Open Job").status(JobStatus.OPEN).build();
        when(jobRepository.findActiveDetailedById(42L)).thenReturn(Optional.of(job));

        assertThatThrownBy(() -> jobService.submitForApproval(42L, principal(10L, Role.EMPLOYER), "127.0.0.1"))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void recommendJobsExcludesAppliedAndRanksByWeightedMatchScore() {
        Skill javaSkill = Skill.builder().id(1L).name("Java").category(SkillCategory.BACKEND).build();
        Skill pythonSkill = Skill.builder().id(2L).name("Python").category(SkillCategory.DATA).build();
        Company company = Company.builder().id(1L).employerId(10L).name("TechViet").build();

        Job strongMatch = Job.builder()
                .id(100L).company(company).title("Java Dev").status(JobStatus.OPEN)
                .salaryMin(BigDecimal.valueOf(1500)).salaryMax(BigDecimal.valueOf(2500))
                .minExperienceYears(2).deadline(LocalDate.of(2027, 2, 1))
                .skills(List.of(JobSkill.builder().skill(javaSkill).requirementType(RequirementType.REQUIRED).weight(5).build()))
                .build();
        Job weakMatch = Job.builder()
                .id(101L).company(company).title("Python Dev").status(JobStatus.OPEN)
                .salaryMin(BigDecimal.valueOf(1500)).salaryMax(BigDecimal.valueOf(2500))
                .minExperienceYears(2).deadline(LocalDate.of(2027, 2, 1))
                .skills(List.of(JobSkill.builder().skill(pythonSkill).requirementType(RequirementType.REQUIRED).weight(5).build()))
                .build();
        Job alreadyApplied = Job.builder()
                .id(102L).company(company).title("Applied Java Dev").status(JobStatus.OPEN)
                .salaryMin(BigDecimal.valueOf(1500)).salaryMax(BigDecimal.valueOf(2500))
                .minExperienceYears(1).deadline(LocalDate.of(2027, 2, 1))
                .skills(List.of(JobSkill.builder().skill(javaSkill).requirementType(RequirementType.REQUIRED).weight(5).build()))
                .build();

        Job untaggedJob = Job.builder()
                .id(103L).company(company).title("Intern, Supply Chain")
                .description("Coordinate warehouse logistics, freight customs, and vendor procurement.")
                .status(JobStatus.OPEN)
                .salaryMin(BigDecimal.ZERO).salaryMax(BigDecimal.ZERO)
                .minExperienceYears(0).deadline(LocalDate.of(2027, 2, 1))
                .skills(List.of())
                .build();

        Resume resume = Resume.builder()
                .id(10L).seekerId(50L).yearsOfExperience(3).expectedSalary(BigDecimal.valueOf(2000))
                .parsedText("Computer Science student skilled in Java, Spring Boot, C++, MySQL, Algorithms.")
                .skills(List.of(ResumeSkill.builder().skill(javaSkill).build()))
                .build();

        when(jobRepository.findOpenJobsForRecommendation(LocalDate.of(2026, 12, 9)))
                .thenReturn(List.of(untaggedJob, weakMatch, alreadyApplied, strongMatch));
        when(applicationRepository.findAppliedJobIdsBySeekerId(50L)).thenReturn(Set.of(102L));
        when(savedJobRepository.findSavedJobIdsBySeekerId(50L)).thenReturn(Set.of());
        when(resumeRepository.findActiveBySeekerId(50L)).thenReturn(List.of(resume));

        List<JobResponse> recommended = jobService.recommendJobs(50L);

        assertThat(recommended).extracting(JobResponse::id).containsExactly(100L, 101L, 103L);
        assertThat(recommended.get(0).matchScore()).isGreaterThan(recommended.get(1).matchScore());
        // Unrelated Supply Chain job with 0 skills must NOT show an inflated 100% match.
        assertThat(recommended.get(2).matchScore()).isLessThan(new BigDecimal("50.00"));
    }

    @Test
    void buildFulltextBooleanQuerySanitizesSpecialOperators() {
        assertThat(JobService.buildFulltextBooleanQuery("Java +Spring -C++")).isEqualTo("+Java* +Spring*");
        assertThat(JobService.buildFulltextBooleanQuery("software engineer")).isEqualTo("+software* +engineer*");
        assertThat(JobService.buildFulltextBooleanQuery("Go AI")).isNull();
    }

    @Test
    void savedJobRejectsNonOpenJobAndSavedSearchRejectsInvalidJsonAndIdor() {
        Job draftJob = Job.builder().id(7L).status(JobStatus.DRAFT).deleted(false).build();
        when(jobRepository.findActiveDetailedById(7L)).thenReturn(Optional.of(draftJob));

        assertThatThrownBy(() -> savedJobService.saveOrUpdateJob(50L, 7L, "note"))
                .isInstanceOf(BadRequestException.class);

        assertThatThrownBy(() -> savedSearchService.createSavedSearch(50L, "Bad Preset", "{not-json"))
                .isInstanceOf(BadRequestException.class);

        SavedSearch otherSearch = new SavedSearch();
        otherSearch.setId(9L);
        otherSearch.setUserId(88L);
        when(savedSearchRepository.findById(9L)).thenReturn(Optional.of(otherSearch));

        assertThatThrownBy(() -> savedSearchService.deleteSavedSearch(50L, 9L))
                .isInstanceOf(ForbiddenException.class);
    }

    private UserPrincipal principal(Long id, Role role) {
        User user = User.builder()
                .id(id)
                .email("user" + id + "@jobfit.vn")
                .passwordHash("hash")
                .fullName("User " + id)
                .role(role)
                .active(true)
                .emailVerified(true)
                .build();
        return UserPrincipal.from(user);
    }
}
