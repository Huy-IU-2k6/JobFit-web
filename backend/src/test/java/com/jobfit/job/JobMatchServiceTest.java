package com.jobfit.job;

import static org.assertj.core.api.Assertions.assertThat;

import com.jobfit.resume.Resume;
import com.jobfit.skill.Skill;
import com.jobfit.skill.SkillCategory;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for the weighted match formula {@code 0.60 x Skill + 0.25 x Exp + 0.15 x Salary}.
 */
class JobMatchServiceTest {

    private final JobMatchService service = new JobMatchService();
    private Job job;

    @BeforeEach
    void setUp() {
        job = Job.builder()
                .id(1L)
                .title("Java Backend Engineer")
                .minExperienceYears(2)
                .salaryMin(new BigDecimal("1500"))
                .salaryMax(new BigDecimal("2000"))
                .build();
        addSkill(1L, "Java", RequirementType.REQUIRED, 3);
        addSkill(2L, "Spring Boot", RequirementType.REQUIRED, 3);
        addSkill(15L, "MySQL", RequirementType.PREFERRED, 3);
    }

    private void addSkill(Long id, String name, RequirementType type, int weight) {
        Skill skill = Skill.builder().id(id).name(name).category(SkillCategory.BACKEND).build();
        job.getSkills().add(JobSkill.builder()
                .id(new JobSkillId(job.getId(), id)).job(job).skill(skill).requirementType(type).weight(weight).build());
    }

    @Test
    @DisplayName("Perfect candidate scores 100.00 with no missing required skills")
    void perfectMatchScores100() {
        MatchResult result = service.calculate(job, Set.of(1L, 2L, 15L), 3, new BigDecimal("1800"));

        assertThat(result.score()).isEqualByComparingTo("100.00");
        assertThat(result.matchedSkills()).containsExactly("Java", "MySQL", "Spring Boot");
        assertThat(result.missingRequiredSkills()).isEmpty();
    }

    @Test
    @DisplayName("REQUIRED skills weigh twice as much as PREFERRED skills")
    void requiredSkillsCountDouble() {
        // Effective weights: Java 6, Spring Boot 6, MySQL 3 -> total 15
        MatchResult onlyPreferred = service.calculate(job, Set.of(15L), 2, null);
        MatchResult onlyOneRequired = service.calculate(job, Set.of(1L), 2, null);

        assertThat(onlyPreferred.skillMatch()).isEqualTo(0.2);
        assertThat(onlyOneRequired.skillMatch()).isEqualTo(0.4);
        assertThat(onlyPreferred.missingRequiredSkills()).containsExactly("Java", "Spring Boot");
        // 100 x (0.6 x 0.2 + 0.25 x 1 + 0.15 x 1) = 52.00
        assertThat(onlyPreferred.score()).isEqualByComparingTo("52.00");
    }

    @Test
    @DisplayName("Experience below the minimum is scored proportionally")
    void experienceIsProportional() {
        MatchResult result = service.calculate(job, Set.of(1L, 2L, 15L), 1, null);

        assertThat(result.experienceMatch()).isEqualTo(0.5);
        // 100 x (0.6 + 0.25 x 0.5 + 0.15) = 87.50
        assertThat(result.score()).isEqualByComparingTo("87.50");
    }

    @Test
    @DisplayName("Salary expectation above the job maximum reduces the salary fit linearly")
    void salaryAboveMaxReducesFit() {
        MatchResult result = service.calculate(job, Set.of(1L, 2L, 15L), 5, new BigDecimal("2500"));

        assertThat(result.salaryFit()).isEqualTo(0.75);
        assertThat(result.score()).isEqualByComparingTo("96.25");
        assertThat(JobMatchService.salaryFit(new BigDecimal("2000"), new BigDecimal("9000"))).isZero();
    }

    @Test
    @DisplayName("Jobs without skills or experience requirements do not penalize candidates")
    void noRequirementsMeansFullFit() {
        Job open = Job.builder().id(2L).minExperienceYears(0).salaryMax(BigDecimal.ZERO).build();

        MatchResult result = service.calculate(open, List.of(), 0, new BigDecimal("5000"));

        assertThat(result.score()).isEqualByComparingTo("100.00");
    }

    @Test
    @DisplayName("Candidate with no matching skills and no experience gets only salary credit")
    void noMatchScoresLow() {
        MatchResult result = service.calculate(job, Set.of(99L), 0, null);

        assertThat(result.score()).isEqualByComparingTo("15.00");
        assertThat(result.matchedSkills()).isEmpty();
    }

    @Test
    @DisplayName("Skill-less jobs with resume text use consistent pairwise TF-IDF fallback across Job Detail and Apply")
    void skillLessJobWithResumeTextUsesTfIdfFallbackConsistently() {
        Job supplyChain = Job.builder()
                .id(3L)
                .title("Intern, Supply Chain")
                .description("Coordinate warehouse logistics, freight customs, and vendor procurement.")
                .minExperienceYears(0)
                .salaryMax(BigDecimal.ZERO)
                .build();
        Resume csResume = Resume.builder()
                .id(10L)
                .title("Computer Science Undergraduate")
                .parsedText("Proficient in Java, Spring Boot, C++, MySQL, Data Structures and Algorithms.")
                .yearsOfExperience(0)
                .build();

        MatchResult detailScore = service.calculate(supplyChain, csResume);
        MatchResult applyScore = service.calculate(supplyChain, csResume);

        assertThat(detailScore.score()).isEqualByComparingTo(applyScore.score());
        assertThat(detailScore.score()).isLessThan(new BigDecimal("50.00"));
        assertThat(detailScore.skillMatch()).isLessThan(0.20);
    }
}
