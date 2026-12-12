package com.jobfit.resume;

import com.jobfit.common.exception.BadRequestException;
import com.jobfit.skill.Skill;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Service;

/**
 * Apache PDFBox based resume parser: extracts plain text from a PDF and detects known skills from the
 * {@code skills} taxonomy using synonym-aware, boundary-safe regular expressions.
 *
 * <p>Skill names containing space-separated alternatives (e.g. {@code "HTML5 / CSS3"}, {@code "C# / .NET"}) are split into
 * aliases alongside common technical synonyms and plurals ({@code REST APIs}, {@code C/C++}, {@code OOP}, {@code GitHub}).
 * Boundaries prevent partial false positives ({@code Java} never matches {@code JavaScript}; {@code C} never matches
 * {@code C++}, {@code C#}, {@code C.}, {@code C-level}, or {@code Grade C}; {@code Go} never matches {@code Go-to};
 * {@code React} requires capitalization when written without {@code .js}).
 */
@Slf4j
@Service
public class PdfParserService {

    static final int MAX_PAGES = 30;
    static final int MAX_TEXT_LENGTH = 200_000;
    private static final int SHORT_ALIAS_LENGTH = 2;

    // English words that collide with tech names when written in lowercase prose (e.g. "react quickly").
    private static final Set<String> CASE_SENSITIVE_ALIASES = Set.of("React", "Swift", "Rust");

    // Non-technical qualifiers that precede standalone "C" in ordinary prose (e.g. "Grade C", "Option C").
    private static final String C_NON_TECH_PREFIX =
            "(?i)(?<!\\b(?:grade|option|class|part|section|appendix|vitamin|plan|series|level|track|tier|type|group|category|block|suite|phase|stage|module)\\s{1,3})";

    private static final Map<String, List<String>> SKILL_SYNONYMS = Map.ofEntries(
            Map.entry("rest api", List.of("REST API", "REST APIs", "RESTful API", "RESTful APIs", "RESTful")),
            Map.entry("c++", List.of("C++", "C/C++", "CPP")),
            Map.entry("c", List.of("C", "C/C++", "C programming", "Embedded C", "ANSI C")),
            Map.entry("go", List.of("Go", "Golang")),
            Map.entry("javascript", List.of("JavaScript", "ECMAScript", "ES6")),
            Map.entry("git", List.of("Git", "GitHub", "GitLab")),
            Map.entry("html5 / css3", List.of("HTML5", "CSS3", "HTML", "CSS")),
            Map.entry("jsp / servlets", List.of("JSP", "Servlet", "Servlets", "Jakarta Servlet")),
            Map.entry("object-oriented programming", List.of("Object-Oriented Programming", "OOP")),
            Map.entry("data structures & algorithms", List.of("Data Structures & Algorithms", "Data Structures", "Algorithms", "DSA")),
            Map.entry("embedded systems", List.of(
                    "Embedded Systems", "Embedded System", "Embedded Software",
                    "Embedded Firmware", "Embedded Linux", "Embedded C",
                    "Firmware", "RTOS", "Microcontroller", "Microcontrollers"
            )),
            Map.entry("microservices", List.of("Microservices", "Microservice")),
            Map.entry("google cloud (gcp)", List.of("Google Cloud", "GCP")),
            Map.entry("api testing (postman)", List.of("Postman", "API Testing")),
            Map.entry("power bi / tableau", List.of("Power BI", "Tableau")),
            Map.entry("node.js", List.of("Node.js", "NodeJS")),
            Map.entry("vue.js", List.of("Vue.js", "VueJS")),
            Map.entry("next.js", List.of("Next.js", "NextJS")),
            Map.entry("express.js", List.of("Express.js", "ExpressJS")),
            Map.entry("react", List.of("React", "React.js", "ReactJS")),
            Map.entry("spring boot", List.of("Spring Boot", "SpringBoot"))
    );

    /**
     * Extracts normalized plain text from PDF bytes.
     *
     * @throws BadRequestException when the PDF is encrypted, corrupted, or too long
     */
    public String extractText(byte[] pdfBytes) {
        try (PDDocument document = Loader.loadPDF(pdfBytes)) {
            if (document.isEncrypted()) {
                throw new BadRequestException("PDF_ENCRYPTED", "Password-protected PDFs cannot be parsed.");
            }
            if (document.getNumberOfPages() > MAX_PAGES) {
                throw new BadRequestException("PDF_TOO_LONG", "Resume PDFs may have at most " + MAX_PAGES + " pages.");
            }
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            String text = normalize(stripper.getText(document));
            return text.length() > MAX_TEXT_LENGTH ? text.substring(0, MAX_TEXT_LENGTH) : text;
        } catch (IOException ex) {
            log.warn("PDF parsing failed: {}", ex.getMessage());
            throw new BadRequestException("PDF_PARSE_FAILED", "The PDF could not be read. Please upload a valid PDF.");
        }
    }

    /**
     * Detects which taxonomy skills appear in the text (used for both PDF resumes and job descriptions).
     *
     * @param text   extracted plain text
     * @param skills candidate skills (usually the full taxonomy)
     * @return detected skills in taxonomy order, without duplicates
     */
    public List<Skill> detectSkills(String text, Collection<Skill> skills) {
        List<Skill> detected = new ArrayList<>();
        if (text == null || text.isBlank() || skills == null) {
            return detected;
        }
        for (Skill skill : skills) {
            if (aliases(skill.getName()).stream().anyMatch(alias -> buildPattern(alias).matcher(text).find())) {
                detected.add(skill);
            }
        }
        return detected;
    }

    /**
     * Detects skills in a job posting, ignoring the company profile, benefits and legal sections.
     * A posting's "Company Description" describes everything the employer does, not this job.
     */
    public List<Skill> detectSkillsInJobDescription(String description, Collection<Skill> skills) {
        return detectSkills(JobDescriptionFilter.jobSpecificText(description), skills);
    }

    static List<String> aliases(String skillName) {
        if (skillName == null || skillName.isBlank()) {
            return List.of();
        }
        Set<String> resolved = new LinkedHashSet<>();
        Arrays.stream(skillName.split("\\s+/\\s+"))
                .map(String::trim)
                .filter(alias -> !alias.isEmpty())
                .forEach(resolved::add);

        List<String> extra = SKILL_SYNONYMS.get(skillName.trim().toLowerCase(Locale.ROOT));
        if (extra != null) {
            resolved.addAll(extra);
        }
        return List.copyOf(resolved);
    }

    static Pattern buildPattern(String alias) {
        // Standalone "C" requires strict guards to avoid "Grade C", "C.", "C-level", "C++", "C#".
        if ("C".equals(alias)) {
            return Pattern.compile("(?<![\\p{L}\\p{N}-])" + C_NON_TECH_PREFIX + "(?-i:C)(?![\\p{L}\\p{N}+#.-])");
        }
        // Standalone "Go" rejects hyphenated English compounds such as "Go-to" or "Go-live".
        if ("Go".equals(alias)) {
            return Pattern.compile("(?<![\\p{L}\\p{N}-])Go(?![\\p{L}\\p{N}+#-])");
        }

        boolean endsWithSymbol = alias.endsWith("+") || alias.endsWith("#");
        String trailingBoundary = endsWithSymbol ? "(?![\\p{L}\\p{N}])" : "(?![\\p{L}\\p{N}+#])";
        String regex = "(?<![\\p{L}\\p{N}])" + Pattern.quote(alias) + trailingBoundary;
        boolean caseSensitive = alias.length() <= SHORT_ALIAS_LENGTH || CASE_SENSITIVE_ALIASES.contains(alias);
        int flags = caseSensitive ? 0 : Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
        return Pattern.compile(regex, flags);
    }

    static String normalize(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace('\u00A0', ' ')
                .replaceAll("[\\t\\x0B\\f\\r ]+", " ")
                .replaceAll(" ?\\n ?", "\n")
                .replaceAll("\\n{3,}", "\n\n")
                .trim();
    }
}
