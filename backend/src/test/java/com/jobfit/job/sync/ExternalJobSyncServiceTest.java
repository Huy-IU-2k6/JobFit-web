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
                arbeitnowJobClient,
                companyRepository,
                jobRepository,
                skillRepository,
                auditLogService,
                FIXED_CLOCK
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
        assertThat(result.importedJobs()).hasSize(1);

        var imported = result.importedJobs().get(0);
        assertThat(imported.status()).isEqualTo(JobStatus.OPEN);
        assertThat(imported.workMode()).isEqualTo("REMOTE");
        assertThat(imported.jobType()).isEqualTo("FULL_TIME");
        assertThat(imported.companyVerificationStatus()).isEqualTo(CompanyVerificationStatus.VERIFIED);
        assertThat(imported.salaryMin()).isEqualByComparingTo("90000.00");
        assertThat(imported.salaryMax()).isEqualByComparingTo("125000.00");
        assertThat(imported.deadline()).isEqualTo(LocalDate.of(2027, 1, 8));
        assertThat(imported.externalUrl()).isEqualTo("https://remotive.com/remote-jobs/software-dev/senior-java-9001");
        assertThat(imported.description())
                .doesNotContain("<script>")
                .contains("Build scalable APIs")
                .contains("https://remotive.com/remote-jobs/software-dev/senior-java-9001");
        assertThat(imported.skills())
                .anySatisfy(s -> {
                    assertThat(s.skillName()).isEqualTo("Java");
                    assertThat(s.requirementType()).isEqualTo(RequirementType.REQUIRED);
                })
                .anySatisfy(s -> {
                    assertThat(s.skillName()).isEqualTo("Docker");
                    assertThat(s.requirementType()).isEqualTo(RequirementType.PREFERRED);
                });

        verify(auditLogService).record(
                eq(1L),
                eq("EXTERNAL_JOB_SYNC"),
                eq(null),
                eq("SYNC_REMOTIVE"),
                eq(null),
                any(),
                eq("127.0.0.1")
        );
    }

    @Test
    void syncGreenhouseFiltersByCountryCityAndWorkModePreservingOfficialCareerUrl() {
        Skill goSkill = Skill.builder().id(10L).name("Go").category(SkillCategory.BACKEND).build();
        NormalizedExternalJob singaporeHybrid = new NormalizedExternalJob(
                "gh-stripe-7001",
                "Stripe Official Careers (Greenhouse)",
                "Staff Infrastructure Engineer (Go)",
                "Stripe",
                "Engineering",
                "Singapore (Hybrid)",
                "HYBRID",
                "FULL_TIME",
                null,
                "<p>Scale payment infrastructure in Singapore using Go.</p>",
                "https://stripe.com/jobs/listing/staff-infra/7001",
                List.of("Engineering")
        );
        NormalizedExternalJob dublinOnsite = new NormalizedExternalJob(
                "gh-stripe-7002",
                "Stripe Official Careers (Greenhouse)",
                "Site Reliability Engineer",
                "Stripe",
                "Engineering",
                "Dublin, Ireland",
                "ONSITE",
                "FULL_TIME",
                null,
                "<p>Onsite role in Dublin.</p>",
                "https://stripe.com/jobs/listing/sre/7002",
                List.of("Engineering")
        );

        when(greenhouseJobClient.fetchBoardJobs("stripe", "Stripe"))
                .thenReturn(List.of(singaporeHybrid, dublinOnsite));
        when(skillRepository.findAllByOrderByNameAsc()).thenReturn(List.of(goSkill));
        when(jobRepository.existsBySlug("gh-stripe-7001")).thenReturn(false);
        when(companyRepository.findByTaxCodeIgnoreCase(any())).thenReturn(Optional.empty());
        stubSavingRepositories();

        ExternalJobSyncRequest request = new ExternalJobSyncRequest(
                "GREENHOUSE", "stripe", "software-dev", "Singapore", "HYBRID", 10
        );
        ExternalJobSyncResponse result = syncService.syncExternalJobs(request, 1L, "127.0.0.1");

        assertThat(result.fetched()).isEqualTo(2);
        assertThat(result.matchedFilters()).isEqualTo(1);
        assertThat(result.imported()).isEqualTo(1);
        assertThat(result.importedJobs().get(0).workMode()).isEqualTo("HYBRID");
        assertThat(result.importedJobs().get(0).location()).isEqualTo("Singapore (Hybrid)");
        assertThat(result.importedJobs().get(0).externalUrl())
                .isEqualTo("https://stripe.com/jobs/listing/staff-infra/7001");
    }

    @Test
    void syncAllContinuesGracefullyWhenOneExternalProviderFails() {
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
        assertThat(result.importedJobs().get(0).externalUrl())
                .isEqualTo("https://www.arbeitnow.com/jobs/companies/berlin-fintech/backend-kotlin");
    }

    @Test
    void parseSalaryRangeAndWorkModeInferenceHandleCommonFormats() {
        BigDecimal[] rangeK = ExternalJobSyncService.parseSalaryRange("$85k - $115k USD");
        assertThat(rangeK[0]).isEqualByComparingTo("85000.00");
        assertThat(rangeK[1]).isEqualByComparingTo("115000.00");

        BigDecimal[] rangeComma = ExternalJobSyncService.parseSalaryRange("$120,000 - $150,000");
        assertThat(rangeComma[0]).isEqualByComparingTo("120000.00");
        assertThat(rangeComma[1]).isEqualByComparingTo("150000.00");

        BigDecimal[] empty = ExternalJobSyncService.parseSalaryRange("Competitive + Equity");
        assertThat(empty[0]).isEqualByComparingTo("0");
        assertThat(empty[1]).isEqualByComparingTo("0");

        assertThat(GreenhouseJobClient.inferWorkMode("Singapore (Hybrid)", "Engineer", "")).isEqualTo("HYBRID");
        assertThat(GreenhouseJobClient.inferWorkMode("Remote - US", "Engineer", "")).isEqualTo("REMOTE");
        assertThat(GreenhouseJobClient.inferWorkMode("Tokyo, Japan", "Engineer", "On-site office role"))
                .isEqualTo("ONSITE");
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
