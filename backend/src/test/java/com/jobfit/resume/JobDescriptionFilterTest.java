package com.jobfit.resume;

import static org.assertj.core.api.Assertions.assertThat;

import com.jobfit.skill.Skill;
import com.jobfit.skill.SkillCategory;
import java.util.List;
import org.junit.jupiter.api.Test;

class JobDescriptionFilterTest {

    /** Shortened from the real Bosch "Internship - SAP Developer" posting that was tagged Embedded Systems. */
    private static final String BOSCH_SAP = """
            Job Description
            About the Opportunity:
            Join Bosch as an SAP Developer Intern and work with Java, JavaScript and SAP Fiori.
            Qualifications
            Basic knowledge of Git and HTML/CSS.
            Additional Information
            Duration: 6 months
            Company Description
            The Bosch Group is a leading global supplier of technology and services.
            This engineering development center will be engaged in developing embedded systems and software.
            """;

    private static final String AXON_STYLE = """
            Join Axon and be a Force for Good
            Axon builds hardware with embedded firmware for public safety.
            Your Impact
            Build web dashboards for customers.
            What You'll Do
            Write React and TypeScript code.
            Benefits that Benefit You
            Medical and Dental Insurance
            Free parking
            """;

    private final PdfParserService parser = new PdfParserService();

    private final List<Skill> catalog = List.of(
            skill(1L, "Embedded Systems"),
            skill(2L, "Java"),
            skill(3L, "JavaScript"),
            skill(4L, "Git"),
            skill(5L, "React"),
            skill(6L, "TypeScript"));

    @Test
    void companyDescriptionIsIgnoredWhenTaggingSkills() {
        List<String> names = parser.detectSkillsInJobDescription(BOSCH_SAP, catalog).stream()
                .map(Skill::getName).toList();

        assertThat(names).contains("Java", "JavaScript", "Git").doesNotContain("Embedded Systems");
    }

    @Test
    void introAndBenefitsAreDroppedButDutiesAreKept() {
        String kept = JobDescriptionFilter.jobSpecificText(AXON_STYLE);

        assertThat(kept).contains("Build web dashboards", "React and TypeScript")
                .doesNotContain("embedded firmware", "Medical and Dental", "Free parking");
    }

    @Test
    void aboutTheRoleIsJobContentButAboutTheCompanyIsNot() {
        String text = """
                About Grab and Our Workplace
                Grab runs embedded payment terminals.
                About the role
                You will write Java services.
                """;

        String kept = JobDescriptionFilter.jobSpecificText(text);

        assertThat(kept).contains("Java services").doesNotContain("payment terminals");
    }

    @Test
    void textWithoutHeadingsIsScannedWhole() {
        String plain = "We need a Java developer who knows Git.";

        assertThat(JobDescriptionFilter.jobSpecificText(plain)).isEqualTo(plain);
    }

    @Test
    void descriptionThatIsOnlyCompanyProfileFallsBackToTheFullText() {
        String onlyCompany = "Company Description\nWe build embedded systems.";

        assertThat(JobDescriptionFilter.jobSpecificText(onlyCompany)).isEqualTo(onlyCompany);
    }

    @Test
    void sentencesAreNeverTreatedAsHeadings() {
        assertThat(JobDescriptionFilter.headingText("Benefits are reviewed every year.")).isNull();
        assertThat(JobDescriptionFilter.headingText("## Company Description")).isEqualTo("Company Description");
        assertThat(JobDescriptionFilter.headingText("**Requirements:**")).isEqualTo("Requirements");
    }

    private static Skill skill(Long id, String name) {
        return Skill.builder().id(id).name(name).category(SkillCategory.BACKEND).build();
    }
}
