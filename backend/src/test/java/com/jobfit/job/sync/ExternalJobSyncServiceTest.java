package com.jobfit.job.sync;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jobfit.admin.audit.AuditLogService;
import com.jobfit.common.exception.ApiException;
import com.jobfit.company.Company;
import com.jobfit.company.CompanyRepository;
import com.jobfit.company.CompanyVerificationStatus;
import com.jobfit.job.Job;
import com.jobfit.job.JobRepository;
import com.jobfit.job.JobStatus;
import com.jobfit.job.RequirementType;
import com.jobfit.job.sync.RemotiveApiPayload.RemotiveJobRecord;
import com.jobfit.resume.PdfParserService;
import com.jobfit.skill.Skill;
import com.jobfit.skill.SkillCategory;
import com.jobfit.skill.SkillRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

@ExtendWith(MockitoExtension.class)
class ExternalJobSyncServiceTest {

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-12-09T10:00:00Z"), ZoneOffset.UTC);

    @Mock
    private RemotiveJobClient remotiveJobClient;
    @Mock
    private GreenhouseJobClient greenhouseJobClient;
    @Mock
    private SmartRecruitersJobClient smartRecruitersJobClient;
    @Mock
    private AshbyJobClient ashbyJobClient;
    @Mock
    private ArbeitnowJobClient arbeitnowJobClient;
    @Mock
    private CompanyRepository companyRepository;
    @Mock
    private JobRepository jobRepository;
    @Mock
    private SkillRepository skillRepository;
    @Mock
    private AuditLogService auditLogService;

    private ExternalJobSyncService syncService;

    @BeforeEach
    void setUp() {
        syncService = new ExternalJobSyncService(
                remotiveJobClient,
                greenhouseJobClient,
                smartRecruitersJobClient,
                ashbyJobClient,
                arbeitnowJobClient,
                companyRepository,
                jobRepository,
                skillRepository,
                new PdfParserService(),
                auditLogService,
                FIXED_CLOCK
        );
    }

    @Test
    void syncVietnamCompaniesInterleavesGrabBoschAxonSkyMavisWithVietnamCityAliases() {
        Skill javaSkill = Skill.builder().id(1L).name("Java").category(SkillCategory.BACKEND).build();
        Skill reactSkill = Skill.builder().id(2L).name("React").category(SkillCategory.FRONTEND).build();

        NormalizedExternalJob grabJob = new NormalizedExternalJob(
                "sr-grab-101",
                "Grab Vietnam Official Careers (SmartRecruiters)",
                "Senior Backend Engineer (Java)",
                "Grab Vietnam",
                "Engineering",
                "Ho Chi Minh City, Vietnam",
                "ONSITE",
                "FULL_TIME",
                null,
                "<p>Build superapp backend in HCMC with Java.</p>",
                "https://jobs.smartrecruiters.com/Grab/101",
                List.of("Engineering")
        );
        NormalizedExternalJob axonJob = new NormalizedExternalJob(
                "gh-axon-202",
                "Axon Official Careers (Greenhouse)",
                "Senior Frontend Engineer (React)",
                "Axon Vietnam",
                "Engineering",
                "HCMC, Vietnam (Hybrid)",
                "HYBRID",
                "FULL_TIME",
                null,
                "<p>Build React apps in Ho Chi Minh City.</p>",
                "https://boards.greenhouse.io/axon/jobs/202",
                List.of("Engineering")
        );
        NormalizedExternalJob axonUsJob = new NormalizedExternalJob(
                "gh-axon-203",
                "Axon Official Careers (Greenhouse)",
                "US Security Engineer",
                "Axon",
                "Security",
                "Scottsdale, Arizona, USA",
                "ONSITE",
                "FULL_TIME",
                null,
                "<p>US office role.</p>",
                "https://boards.greenhouse.io/axon/jobs/203",
                List.of("Security")
        );
        NormalizedExternalJob skyMavisJob = new NormalizedExternalJob(
                "ashby-skymavis-303",
                "Sky Mavis Official Careers (Ashby)",
                "Senior Game Backend Engineer",
                "Sky Mavis",
                "Engineering",
                "Ho Chi Minh City, Vietnam",
                "HYBRID",
                "FULL_TIME",
                null,
                "<p>Build Web3 gaming infrastructure in Vietnam.</p>",
                "https://jobs.ashbyhq.com/skymavis/303",
                List.of("Engineering")
        );

        when(smartRecruitersJobClient.fetchCompanyJobs(eq("Grab"), any(), eq("vn"), anyInt()))
                .thenReturn(List.of(grabJob));
        when(smartRecruitersJobClient.fetchCompanyJobs(eq("BoschGroup"), any(), eq("vn"), anyInt()))
                .thenReturn(List.of());
        when(smartRecruitersJobClient.fetchCompanyJobs(eq("KMSTechnology"), any(), eq("vn"), anyInt()))
                .thenReturn(List.of());
        when(smartRecruitersJobClient.fetchCompanyJobs(eq("SmartOSC"), any(), eq("vn"), anyInt()))
                .thenReturn(List.of());
        when(smartRecruitersJobClient.fetchCompanyJobs(eq("Endava"), any(), eq("vn"), anyInt()))
                .thenReturn(List.of());
        when(smartRecruitersJobClient.fetchCompanyJobs(eq("NielsenIQ"), any(), eq("vn"), anyInt()))
                .thenReturn(List.of());
        when(ashbyJobClient.fetchBoardJobs(eq("skymavis"), any())).thenReturn(List.of(skyMavisJob));
        when(ashbyJobClient.fetchBoardJobs(eq("what3words"), any())).thenReturn(List.of());
        when(greenhouseJobClient.fetchBoardJobs(eq("axon"), any())).thenReturn(List.of(axonJob, axonUsJob));
        when(smartRecruitersJobClient.enrichPostingDetails(any())).thenAnswer(inv -> inv.getArgument(0));

        when(skillRepository.findAllByOrderByNameAsc()).thenReturn(List.of(javaSkill, reactSkill));
        when(jobRepository.existsBySlug(any())).thenReturn(false);
        when(companyRepository.findByTaxCodeIgnoreCase(any())).thenReturn(Optional.empty());
        stubSavingRepositories();

        ExternalJobSyncRequest request = new ExternalJobSyncRequest(
                "VIETNAM_COMPANIES", null, "software-dev", "Ho Chi Minh", null, 10
        );
        ExternalJobSyncResponse result = syncService.syncExternalJobs(request, 1L, "127.0.0.1");

        // US Axon role is excluded automatically by VIETNAM_COMPANIES; HCMC alias matches both HCMC and Ho Chi Minh City.
        assertThat(result.imported()).isEqualTo(3);
        assertThat(result.importedJobs())
                .extracting(j -> j.externalUrl())
                .containsExactlyInAnyOrder(
                        "https://jobs.smartrecruiters.com/Grab/101",
                        "https://boards.greenhouse.io/axon/jobs/202",
                        "https://jobs.ashbyhq.com/skymavis/303"
                );
        verify(auditLogService).record(
                eq(1L),
                eq("EXTERNAL_JOB_SYNC"),
                eq(null),
                eq("SYNC_VIETNAM_COMPANIES"),
                eq(null),
                any(),
                eq("127.0.0.1")
        );
    }

    @Test
    void syncFromRemotiveImportsSanitizedJobsLinksSkillsAndSkipsDuplicates() {
        Skill javaSkill = Skill.builder().id(1L).name("Java").category(SkillCategory.BACKEND).build();
        Skill dockerSkill = Skill.builder().id(2L).name("Docker").category(SkillCategory.DEVOPS).build();
        Skill reactSkill = Skill.builder().id(3L).name("React").category(SkillCategory.FRONTEND).build();

        RemotiveJobRecord freshJob = new RemotiveJobRecord(
                9001L,
                "https://remotive.com/remote-jobs/software-dev/senior-java-9001",
                "Senior Java Backend Engineer",
                "Acme Cloud Labs",
                "Software Development",
                List.of("java", "microservices"),
                "full_time",
                "2026-12-08T12:00:00",
                "Worldwide",
                "$90k - $125k",
                "<p>Build scalable APIs with <b>Java</b> and Docker.<script>alert('xss')</script></p>"
        );
        RemotiveJobRecord duplicateJob = new RemotiveJobRecord(
                9002L,
                "https://remotive.com/remote-jobs/software-dev/already-synced-9002",
                "Existing React Engineer",
                "Acme Cloud Labs",
                "Software Development",
                List.of("react"),
                "contract",
                "2026-12-08T12:00:00",
                "Worldwide",
                "",
                "<p>React frontend</p>"
        );

        when(remotiveJobClient.fetchJobs(eq("software-dev"), anyInt())).thenReturn(List.of(freshJob, duplicateJob));
        when(skillRepository.findAllByOrderByNameAsc()).thenReturn(List.of(javaSkill, dockerSkill, reactSkill));
        when(jobRepository.existsBySlug("remotive-9001")).thenReturn(false);
        when(jobRepository.existsBySlug("remotive-9002")).thenReturn(true);
        when(companyRepository.findByTaxCodeIgnoreCase(any())).thenReturn(Optional.empty());
        stubSavingRepositories();

        ExternalJobSyncResponse result = syncService.syncFromRemotive("software-dev", 10, 1L, "127.0.0.1");

        assertThat(result.fetched()).isEqualTo(2);
        assertThat(result.imported()).isEqualTo(1);
        assertThat(result.skippedDuplicates()).isEqualTo(1);
        assertThat(result.companiesCreated()).isEqualTo(1);
        assertThat(result.skillsLinked()).isEqualTo(2);

        var imported = result.importedJobs().get(0);
        assertThat(imported.status()).isEqualTo(JobStatus.OPEN);
        assertThat(imported.workMode()).isEqualTo("REMOTE");
        assertThat(imported.companyVerificationStatus()).isEqualTo(CompanyVerificationStatus.VERIFIED);
        assertThat(imported.salaryMin()).isEqualByComparingTo("90000.00");
        assertThat(imported.salaryMax()).isEqualByComparingTo("125000.00");
        assertThat(imported.deadline()).isEqualTo(LocalDate.of(2027, 1, 8));
        assertThat(imported.externalUrl()).isEqualTo("https://remotive.com/remote-jobs/software-dev/senior-java-9001");
        assertThat(imported.description()).doesNotContain("<script>");
        assertThat(imported.skills())
                .anySatisfy(s -> {
                    assertThat(s.skillName()).isEqualTo("Java");
                    assertThat(s.requirementType()).isEqualTo(RequirementType.REQUIRED);
                })
                .anySatisfy(s -> {
                    assertThat(s.skillName()).isEqualTo("Docker");
                    assertThat(s.requirementType()).isEqualTo(RequirementType.PREFERRED);
                });
    }

    @Test
    void syncAllContinuesGracefullyWhenOtherProvidersFail() {
        NormalizedExternalJob berlinOnsite = new NormalizedExternalJob(
                "an-abc1234567890000",
                "Arbeitnow Public API",
                "Backend Kotlin Engineer",
                "Berlin FinTech GmbH",
                "Software",
                "Berlin, Germany",
                "ONSITE",
                "FULL_TIME",
                null,
                "<p>Onsite backend engineering in Berlin.</p>",
                "https://www.arbeitnow.com/jobs/companies/berlin-fintech/backend-kotlin",
                List.of("Software")
        );

        when(smartRecruitersJobClient.fetchCompanyJobs(any(), any(), any(), anyInt()))
                .thenThrow(new ApiException(HttpStatus.BAD_GATEWAY, "EXTERNAL_API_UNAVAILABLE", "Down"));
        when(ashbyJobClient.fetchBoardJobs(any(), any()))
                .thenThrow(new ApiException(HttpStatus.BAD_GATEWAY, "EXTERNAL_API_UNAVAILABLE", "Down"));
        when(greenhouseJobClient.fetchBoardJobs(any(), any()))
                .thenThrow(new ApiException(HttpStatus.BAD_GATEWAY, "EXTERNAL_API_UNAVAILABLE", "Down"));
        when(arbeitnowJobClient.fetchJobs()).thenReturn(List.of(berlinOnsite));
        when(remotiveJobClient.fetchJobs(any(), anyInt()))
                .thenThrow(new ApiException(HttpStatus.BAD_GATEWAY, "EXTERNAL_API_UNAVAILABLE", "Down"));
        when(skillRepository.findAllByOrderByNameAsc()).thenReturn(List.of());
        when(jobRepository.existsBySlug("an-abc1234567890000")).thenReturn(false);
        when(companyRepository.findByTaxCodeIgnoreCase(any())).thenReturn(Optional.empty());
        stubSavingRepositories();

        ExternalJobSyncRequest request = new ExternalJobSyncRequest("ALL", null, "software-dev", "Berlin", "ONSITE", 5);
        ExternalJobSyncResponse result = syncService.syncExternalJobs(request, 1L, "127.0.0.1");

        assertThat(result.imported()).isEqualTo(1);
        assertThat(result.importedJobs().get(0).workMode()).isEqualTo("ONSITE");
    }

    @Test
    void parseSalaryRangeAndVietnamCityAliasesWorkCorrectly() {
        BigDecimal[] rangeK = ExternalJobSyncService.parseSalaryRange("$85k - $115k USD");
        assertThat(rangeK[0]).isEqualByComparingTo("85000.00");
        assertThat(rangeK[1]).isEqualByComparingTo("115000.00");

        NormalizedExternalJob hcmcJob = new NormalizedExternalJob(
                "s1", "src", "Dev", "Co", "IT", "HCMC, Vietnam", "HYBRID", "FULL_TIME", null, "", "", List.of()
        );
        NormalizedExternalJob hanoiJob = new NormalizedExternalJob(
                "s2", "src", "Dev", "Co", "IT", "Ha Noi", "ONSITE", "FULL_TIME", null, "", "", List.of()
        );
        assertThat(ExternalJobSyncService.matchesLocation(hcmcJob, "Ho Chi Minh")).isTrue();
        assertThat(ExternalJobSyncService.matchesLocation(hanoiJob, "Hanoi")).isTrue();
        assertThat(ExternalJobSyncService.matchesLocation(hanoiJob, "Vietnam")).isTrue();
        assertThat(ExternalJobSyncService.matchesLocation(hanoiJob, "Singapore")).isFalse();
    }

    @Test
    void extractMinExperienceYearsReadsQualificationsAndAvoidsFakeJuniorRequirement() {
        String endavaJuniorDesc = """
                Company Description Over 20 years of experience delivering software globally.
                Job Description Develop 5G Radio software in C++ and Linux.
                Qualifications If you are studying or have just graduated from University with a Bachelor Degree in Computer Science.
                """;
        assertThat(ExternalJobSyncService.extractMinExperienceYears(
                "Junior Software Engineer (C/C++, Linux)", endavaJuniorDesc)).isZero();

        assertThat(ExternalJobSyncService.extractMinExperienceYears(
                "Junior Java Developer", "Qualifications: At least 1 year of backend Java experience.")).isEqualTo(1);

        assertThat(ExternalJobSyncService.extractMinExperienceYears(
                "Backend Engineer", "Requirements: 3-5 years of software development experience.")).isEqualTo(3);

        assertThat(ExternalJobSyncService.extractMinExperienceYears(
                "Software Engineer", "Requirements: Up to 1 year of experience; fresh graduates welcome.")).isZero();

        assertThat(ExternalJobSyncService.extractMinExperienceYears(
                "Senior Backend Engineer", "Design distributed systems.")).isEqualTo(3);

        assertThat(ExternalJobSyncService.extractMinExperienceYears(
                "Staff Platform Architect", "Lead cloud architecture.")).isEqualTo(5);
    }

    @Test
    void syncDeduplicatesSameCompanyTitleAndLocationAcrossDifferentPostingSlugs() {
        NormalizedExternalJob first = new NormalizedExternalJob(
                "sr-boschgroup-1001", "Bosch Official Careers", "Software Engineer (Java)",
                "Bosch Group", "Software", "Ho Chi Minh City, Vietnam", "HYBRID", "FULL_TIME",
                null, "<p>Build Java backend systems</p>", "https://jobs.smartrecruiters.com/BoschGroup/1001", List.of()
        );
        NormalizedExternalJob duplicateInBatch = new NormalizedExternalJob(
                "sr-boschgroup-1002", "Bosch Official Careers", "Software Engineer (Java)",
                "Bosch Group", "Software", "Ho Chi Minh City, Vietnam", "HYBRID", "FULL_TIME",
                null, "<p>Build Java backend systems</p>", "https://jobs.smartrecruiters.com/BoschGroup/1002", List.of()
        );
        NormalizedExternalJob duplicateInDb = new NormalizedExternalJob(
                "sr-boschgroup-1003", "Bosch Official Careers", "Senior QA Engineer",
                "Bosch Group", "QA", "Ho Chi Minh City, Vietnam", "ONSITE", "FULL_TIME",
                null, "<p>QA automation</p>", "https://jobs.smartrecruiters.com/BoschGroup/1003", List.of()
        );

        when(smartRecruitersJobClient.fetchCompanyJobs(eq("BoschGroup"), any(), any(), anyInt()))
                .thenReturn(List.of(first, duplicateInBatch, duplicateInDb));
        when(skillRepository.findAllByOrderByNameAsc()).thenReturn(List.of());
        when(jobRepository.existsBySlug(any())).thenReturn(false);
        when(jobRepository.existsActiveByTitleCompanyAndLocation("Software Engineer (Java)", "Bosch Group", "Ho Chi Minh City, Vietnam"))
                .thenReturn(false);
        when(jobRepository.existsActiveByTitleCompanyAndLocation("Senior QA Engineer", "Bosch Group", "Ho Chi Minh City, Vietnam"))
                .thenReturn(true);
        when(companyRepository.findByTaxCodeIgnoreCase(any())).thenReturn(Optional.empty());
        stubSavingRepositories();

        ExternalJobSyncResponse result = syncService.syncExternalJobs(
                new ExternalJobSyncRequest("SMARTRECRUITERS", "BoschGroup", null, "Ho Chi Minh", null, 10),
                1L,
                "127.0.0.1"
        );

        assertThat(result.imported()).isEqualTo(1);
        assertThat(result.skippedDuplicates()).isEqualTo(2);
        assertThat(result.importedJobs()).extracting(j -> j.title()).containsExactly("Software Engineer (Java)");
    }

    private void stubSavingRepositories() {
        AtomicLong companyIds = new AtomicLong(100);
        when(companyRepository.save(any(Company.class))).thenAnswer(inv -> {
            Company c = inv.getArgument(0);
            if (c.getId() == null) {
                c.setId(companyIds.incrementAndGet());
            }
            return c;
        });

        AtomicLong jobIds = new AtomicLong(500);
        when(jobRepository.save(any(Job.class))).thenAnswer(inv -> {
            Job j = inv.getArgument(0);
            if (j.getId() == null) {
                j.setId(jobIds.incrementAndGet());
            }
            return j;
        });
    }
}
