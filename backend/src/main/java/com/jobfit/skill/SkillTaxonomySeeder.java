package com.jobfit.skill;

import com.jobfit.job.Job;
import com.jobfit.job.JobRepository;
import com.jobfit.job.JobSkill;
import com.jobfit.job.JobSkillId;
import com.jobfit.job.RequirementType;
import com.jobfit.job.sync.ExternalJobSyncService;
import com.jobfit.resume.PdfParserService;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Idempotently ensures core IT skills (such as C++, C, JavaScript, SQL, Git, OOP, DSA,
 * Embedded Systems, Spring Security, Microservices) exist in the {@code skills} taxonomy
 * on application startup and backfills newly added skills onto already-synced external jobs.
 *
 * <p>Uses {@link ObjectProvider} rather than {@code @ConditionalOnBean} so the bean is always
 * registered in production (where JPA repositories are created after component scanning) while
 * cleanly no-oping in {@code @WebMvcTest} slices that exclude JPA.</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SkillTaxonomySeeder implements ApplicationRunner {

    private static final int MAX_SKILLS_PER_JOB = 6;

    private record SeedSkill(String name, SkillCategory category, String description) {}

    private static final List<SeedSkill> SUPPLEMENTAL_SKILLS = List.of(
            new SeedSkill("C++", SkillCategory.BACKEND, "Systems, embedded, and high-performance C++ development"),
            new SeedSkill("C", SkillCategory.BACKEND, "Low-level systems and embedded C programming"),
            new SeedSkill("JavaScript", SkillCategory.FRONTEND, "Modern ES6+ client-side and full-stack JavaScript"),
            new SeedSkill("SQL", SkillCategory.DATABASE, "Structured Query Language for relational databases"),
            new SeedSkill("Git", SkillCategory.DEVOPS, "Distributed version control with Git, GitHub, and GitLab"),
            new SeedSkill("JSP / Servlets", SkillCategory.BACKEND, "Jakarta EE server-side web development"),
            new SeedSkill("Spring Security", SkillCategory.BACKEND, "Authentication, JWT, OAuth2, and RBAC in Spring"),
            new SeedSkill("Microservices", SkillCategory.BACKEND, "Distributed microservice architecture and resilience"),
            new SeedSkill("Embedded Systems", SkillCategory.BACKEND, "Firmware, RTOS, and embedded software engineering"),
            new SeedSkill("PHP", SkillCategory.BACKEND, "Server-side web engineering with PHP and Laravel"),
            new SeedSkill("Rust", SkillCategory.BACKEND, "Memory-safe systems and high-throughput backend development"),
            new SeedSkill("Express.js", SkillCategory.BACKEND, "Minimalist Node.js web application framework"),
            new SeedSkill("Angular", SkillCategory.FRONTEND, "Enterprise TypeScript single-page application framework"),
            new SeedSkill("Azure", SkillCategory.DEVOPS, "Microsoft Azure cloud infrastructure and DevOps"),
            new SeedSkill("Google Cloud (GCP)", SkillCategory.DEVOPS, "Google Cloud Platform compute, storage, and GKE"),
            new SeedSkill("GitHub Actions", SkillCategory.DEVOPS, "Automated CI/CD workflows on GitHub"),
            new SeedSkill("Android", SkillCategory.MOBILE, "Native Android SDK and mobile app architecture"),
            new SeedSkill("iOS", SkillCategory.MOBILE, "Native iOS SDK and mobile application engineering"),
            new SeedSkill("Power BI / Tableau", SkillCategory.DATA, "Business intelligence visualization and reporting"),
            new SeedSkill("API Testing (Postman)", SkillCategory.QA, "Automated REST API test suites and contract testing"),
            new SeedSkill("Object-Oriented Programming", SkillCategory.SOFT_SKILL, "SOLID principles, design patterns, and OOP fundamentals"),
            new SeedSkill("Data Structures & Algorithms", SkillCategory.SOFT_SKILL, "Algorithmic problem solving, complexity, and data structures")
    );

    private final ObjectProvider<SkillRepository> skillRepositoryProvider;
    private final ObjectProvider<JobRepository> jobRepositoryProvider;
    private final ObjectProvider<PdfParserService> pdfParserServiceProvider;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        SkillRepository skillRepository = skillRepositoryProvider.getIfAvailable();
        if (skillRepository == null) {
            return;
        }
        int added = 0;
        for (SeedSkill entry : SUPPLEMENTAL_SKILLS) {
            if (!skillRepository.existsByNameIgnoreCase(entry.name())) {
                skillRepository.save(Skill.builder()
                        .name(entry.name())
                        .category(entry.category())
                        .description(entry.description())
                        .build());
                added++;
            }
        }
        if (added > 0) {
            log.info("SkillTaxonomySeeder added {} supplemental IT skills to taxonomy", added);
        }

        backfillExternalJobSkills(skillRepository);
    }

    private void backfillExternalJobSkills(SkillRepository skillRepository) {
        JobRepository jobRepository = jobRepositoryProvider.getIfAvailable();
        PdfParserService parser = pdfParserServiceProvider.getIfAvailable();
        if (jobRepository == null || parser == null) {
            return;
        }

        List<Job> externalJobs = jobRepository.findAllActiveExternalJobs();
        if (externalJobs.isEmpty()) {
            return;
        }

        List<Skill> catalog = skillRepository.findAllByOrderByNameAsc();
        int enrichedJobs = 0;
        int addedLinks = 0;
        int deduplicatedJobs = 0;
        Set<String> seenExternalKeys = new HashSet<>();

        for (Job job : externalJobs) {
            String companyName = job.getCompany() != null ? job.getCompany().getName() : "";
            String dedupeKey = ExternalJobSyncService.buildDedupeKey(companyName, job.getTitle(), job.getLocation());
            if (!seenExternalKeys.add(dedupeKey)) {
                job.setDeleted(true);
                jobRepository.save(job);
                deduplicatedJobs++;
                continue;
            }

            boolean modified = false;

            if (job.getDescription() != null
                    && (job.getDescription().contains("&amp;") || job.getDescription().contains("&nbsp;"))) {
                job.setDescription(job.getDescription().replace("&amp;", "&").replace("&nbsp;", " "));
                modified = true;
            }

            int accurateMinExp = ExternalJobSyncService.extractMinExperienceYears(job.getTitle(), job.getDescription());
            if (!Integer.valueOf(accurateMinExp).equals(job.getMinExperienceYears())) {
                job.setMinExperienceYears(accurateMinExp);
                modified = true;
            }

            List<Skill> titleMatches = parser.detectSkills(job.getTitle(), catalog);
            List<Skill> bodyMatches = parser.detectSkillsInJobDescription(job.getDescription(), catalog);

            Set<Long> validDetectedSkillIds = new HashSet<>();
            for (Skill s : titleMatches) {
                validDetectedSkillIds.add(s.getId());
            }
            for (Skill s : bodyMatches) {
                validDetectedSkillIds.add(s.getId());
            }

            // Prune stale false-positive skill links on already-synced external jobs (e.g. "embedded in a team", "react quickly").
            boolean removedStale = job.getSkills().removeIf(
                    js -> js.getSkill() != null && !validDetectedSkillIds.contains(js.getSkill().getId())
            );
            if (removedStale) {
                modified = true;
            }

            if (job.getSkills().size() < MAX_SKILLS_PER_JOB) {
                Set<Long> existingSkillIds = new HashSet<>();
                for (JobSkill js : job.getSkills()) {
                    if (js.getSkill() != null) {
                        existingSkillIds.add(js.getSkill().getId());
                    }
                }

                for (Skill skill : titleMatches) {
                    if (job.getSkills().size() >= MAX_SKILLS_PER_JOB) {
                        break;
                    }
                    if (existingSkillIds.add(skill.getId())) {
                        job.getSkills().add(JobSkill.builder()
                                .id(new JobSkillId(job.getId(), skill.getId()))
                                .job(job)
                                .skill(skill)
                                .requirementType(RequirementType.REQUIRED)
                                .weight(4)
                                .build());
                        modified = true;
                        addedLinks++;
                    }
                }

                for (Skill skill : bodyMatches) {
                    if (job.getSkills().size() >= MAX_SKILLS_PER_JOB) {
                        break;
                    }
                    if (existingSkillIds.add(skill.getId())) {
                        job.getSkills().add(JobSkill.builder()
                                .id(new JobSkillId(job.getId(), skill.getId()))
                                .job(job)
                                .skill(skill)
                                .requirementType(RequirementType.PREFERRED)
                                .weight(2)
                                .build());
                        modified = true;
                        addedLinks++;
                    }
                }
            }

            if (modified) {
                jobRepository.save(job);
                enrichedJobs++;
            }
        }

        if (enrichedJobs > 0 || deduplicatedJobs > 0) {
            log.info("SkillTaxonomySeeder enriched {} existing synced jobs (+{} skills) and removed {} duplicate external postings",
                    enrichedJobs, addedLinks, deduplicatedJobs);
        }
    }
}
