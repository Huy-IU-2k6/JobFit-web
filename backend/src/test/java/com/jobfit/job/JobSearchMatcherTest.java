package com.jobfit.job;

import static org.assertj.core.api.Assertions.assertThat;

import com.jobfit.company.Company;
import com.jobfit.skill.Skill;
import com.jobfit.skill.SkillCategory;
import java.util.List;
import org.junit.jupiter.api.Test;

class JobSearchMatcherTest {

    private final JobSearchMatcher matcher = new JobSearchMatcher();

    @Test
    void softwareEngineerSearchExcludesSupplyChainInternWithBoschCorporateBoilerplate() {
        Company bosch = Company.builder().id(1L).name("Bosch Group").build();

        Job supplyChainIntern = Job.builder()
                .id(1L)
                .company(bosch)
                .title("Intern, Supply Chain")
                .description("""
                        Company Description
                        About Bosch Group: The Bosch Group is a leading global supplier of technology and services,
                        combining engineering excellence and software solutions across 418,000 associates worldwide.
                        Job Description
                        Coordinate warehouse logistics, purchase orders, vendor delivery tracking, and inventory audits.
                        Qualifications
                        Undergraduate in Business Administration, Logistics, or Supply Chain Management.
                        Source: Bosch Group Official Careers (https://jobs.smartrecruiters.com/BoschGroup/123)
                        """)
                .skills(List.of())
                .build();

        Job embeddedSoftware = Job.builder()
                .id(2L)
                .company(bosch)
                .title("[BGSV] 30 Fresher Embedded Software Engineers (C/C++)")
                .description("""
                        Job Description
                        Develop embedded C/C++ firmware for automotive electronic control units.
                        Qualifications
                        Strong knowledge of C/C++, microcontrollers, and Python scripting.
                        """)
                .skills(List.of(
                        JobSkill.builder().skill(Skill.builder().id(1L).name("C++").category(SkillCategory.BACKEND).build()).build(),
                        JobSkill.builder().skill(Skill.builder().id(2L).name("Python").category(SkillCategory.BACKEND).build()).build()
                ))
                .build();

        Job exactTitle = Job.builder()
                .id(3L)
                .company(bosch)
                .title("Junior Software Engineer")
                .description("Build scalable backend services using Java and Spring Boot.")
                .skills(List.of())
                .build();

        assertThat(matcher.scoreRelevance(supplyChainIntern, "software engineer")).isZero();
        assertThat(matcher.scoreRelevance(embeddedSoftware, "software engineer")).isGreaterThan(0.0);
        assertThat(matcher.scoreRelevance(exactTitle, "software engineer"))
                .isGreaterThan(matcher.scoreRelevance(embeddedSoftware, "software engineer"));
    }

    @Test
    void exactBoundaryMatchingPreventsJavaVsJavaScriptAndGoVsGoodFalsePositives() {
        Company tech = Company.builder().id(1L).name("TechViet").build();

        Job jsFrontend = Job.builder()
                .id(10L)
                .company(tech)
                .title("Frontend Developer (JavaScript & React)")
                .description("Build interactive UIs with JavaScript, TypeScript, and React. Good communication skills.")
                .skills(List.of(
                        JobSkill.builder().skill(Skill.builder().id(1L).name("JavaScript").category(SkillCategory.FRONTEND).build()).build()
                ))
                .build();

        Job javaBackend = Job.builder()
                .id(11L)
                .company(tech)
                .title("Backend Developer (Java / Spring Boot)")
                .description("Design REST APIs in Java and MySQL.")
                .skills(List.of(
                        JobSkill.builder().skill(Skill.builder().id(2L).name("Java").category(SkillCategory.BACKEND).build()).build()
                ))
                .build();

        Job golangBackend = Job.builder()
                .id(12L)
                .company(tech)
                .title("Backend Engineer (Go)")
                .description("High-throughput services written in Go.")
                .skills(List.of(
                        JobSkill.builder().skill(Skill.builder().id(3L).name("Go").category(SkillCategory.BACKEND).build()).build()
                ))
                .build();

        assertThat(matcher.scoreRelevance(jsFrontend, "java")).isZero();
        assertThat(matcher.scoreRelevance(javaBackend, "java")).isGreaterThan(0.0);
        assertThat(matcher.scoreRelevance(jsFrontend, "go")).isZero();
        assertThat(matcher.scoreRelevance(golangBackend, "go")).isGreaterThan(0.0);
    }

    @Test
    void supportsSpecialTechSymbolsAndCrossFieldCompanySkillSearch() {
        Company bosch = Company.builder().id(1L).name("Bosch Group").build();
        Job cppJob = Job.builder()
                .id(20L)
                .company(bosch)
                .title("Fresher Embedded Software Engineers (C/C++)")
                .description("Work with C/C++ microcontrollers.")
                .skills(List.of(
                        JobSkill.builder().skill(Skill.builder().id(1L).name("C++").category(SkillCategory.BACKEND).build()).build()
                ))
                .build();

        assertThat(matcher.scoreRelevance(cppJob, "c++")).isGreaterThan(0.0);
        assertThat(matcher.scoreRelevance(cppJob, "bosch c++")).isGreaterThan(0.0);
        assertThat(matcher.scoreRelevance(cppJob, "grab c++")).isZero();
    }
}
