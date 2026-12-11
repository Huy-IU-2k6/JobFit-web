package com.jobfit.resume;

import static org.assertj.core.api.Assertions.assertThat;

import com.jobfit.skill.Skill;
import com.jobfit.skill.SkillCategory;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for the case-insensitive, word-boundary skill matcher used after PDFBox text extraction.
 */
class PdfSkillDetectionTest {

    private final PdfParserService parser = new PdfParserService();

    private static Skill skill(long id, String name) {
        return Skill.builder().id(id).name(name).category(SkillCategory.BACKEND).build();
    }

    private final List<Skill> taxonomy = List.of(
            skill(1, "Java"), skill(3, "Node.js"), skill(5, "Go"), skill(6, "C# / .NET"),
            skill(9, "React"), skill(10, "TypeScript"), skill(14, "HTML5 / CSS3"), skill(15, "MySQL"),
            skill(23, "CI/CD"), skill(32, "React Native"), skill(37, "JUnit / Mockito"));

    private List<String> detect(String text) {
        return parser.detectSkills(text, taxonomy).stream().map(Skill::getName).toList();
    }

    @Test
    @DisplayName("Detects skills case-insensitively, including names with symbols and aliases")
    void detectsSkills() {
        String text = "Built REST services in JAVA and node.js, a .NET admin portal, MySQL tuning, "
                + "CI/CD pipelines, and css3 layouts. Testing with Mockito.";

        assertThat(detect(text)).containsExactly("Java", "Node.js", "C# / .NET", "HTML5 / CSS3", "MySQL",
                "CI/CD", "JUnit / Mockito");
    }

    @Test
    @DisplayName("Word boundaries prevent partial matches (JavaScript is not Java, MySQLi is not MySQL)")
    void respectsWordBoundaries() {
        assertThat(detect("Expert in JavaScript and MySQLi drivers")).isEmpty();
    }

    @Test
    @DisplayName("Short aliases like Go are matched case-sensitively to avoid ordinary words")
    void shortAliasesAreCaseSensitive() {
        assertThat(detect("I will go the extra mile")).isEmpty();
        assertThat(detect("Microservices written in Go and React Native apps"))
                .containsExactly("Go", "React", "React Native");
    }

    @Test
    @DisplayName("Empty or missing text detects nothing")
    void emptyText() {
        assertThat(detect("")).isEmpty();
        assertThat(parser.detectSkills(null, taxonomy)).isEmpty();
    }

    @Test
    @DisplayName("Text normalization collapses whitespace and blank lines")
    void normalizesText() {
        assertThat(PdfParserService.normalize("Java\t\t Spring \r\n\n\n\nMySQL\u00A0 8 "))
                .isEqualTo("Java Spring\n\nMySQL 8");
    }

    @Test
    @DisplayName("Detects C++, JavaScript, REST APIs, SQL, Git, JSP, OOP, and DSA accurately from student CVs")
    void detectsExpandedStudentCvSkillsWithoutFalsePositives() {
        List<Skill> expanded = List.of(
                skill(1, "Java"),
                skill(2, "Spring Boot"),
                skill(4, "Python"),
                skill(7, "REST API"),
                skill(15, "MySQL"),
                skill(41, "C++"),
                skill(42, "C"),
                skill(43, "JavaScript"),
                skill(44, "SQL"),
                skill(45, "Git"),
                skill(46, "JSP / Servlets"),
                skill(61, "Object-Oriented Programming"),
                skill(62, "Data Structures & Algorithms")
        );

        String studentCv = """
                TECHNICAL SKILLS
                - Programming Languages: C++, Java, Python, JavaScript
                - Backend Development: Java Spring Boot, JSP, REST APIs
                - Databases: MySQL, SQL
                - Tools: Git, GitHub, Visual Studio Code, IntelliJ IDEA
                - Core Concepts: Object-Oriented Programming, Data Structures, Algorithms
                """;

        List<String> matched = parser.detectSkills(studentCv, expanded).stream().map(Skill::getName).toList();

        assertThat(matched).containsExactlyInAnyOrder(
                "Java", "Spring Boot", "Python", "REST API", "MySQL",
                "C++", "JavaScript", "SQL", "Git", "JSP / Servlets",
                "Object-Oriented Programming", "Data Structures & Algorithms"
        );
        // C++ alone must not falsely trigger standalone C.
        assertThat(matched).doesNotContain("C");
    }

    @Test
    @DisplayName("Avoids prose false positives for react, embedded, Go-to, Grade C, and initials like C.")
    void avoidsProseFalsePositivesForAmbiguousSkills() {
        List<Skill> ambiguousTaxonomy = List.of(
                skill(5, "Go"),
                skill(9, "React"),
                skill(42, "C"),
                skill(49, "Embedded Systems")
        );

        String prose = "Able to react quickly to feedback, embedded in a cross-functional team, "
                + "Go-to person for vendor logistics, Grade C safety protocol, John C. Smith, C-level reporting.";

        assertThat(parser.detectSkills(prose, ambiguousTaxonomy)).isEmpty();

        String genuine = "Built Embedded Software in C/C++ and microservices in Go with a React.js dashboard.";
        assertThat(parser.detectSkills(genuine, ambiguousTaxonomy))
                .extracting(Skill::getName)
                .containsExactlyInAnyOrder("Go", "React", "C", "Embedded Systems");
    }
}
