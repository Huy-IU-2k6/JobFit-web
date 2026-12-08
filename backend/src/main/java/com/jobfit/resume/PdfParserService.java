package com.jobfit.resume;

import com.jobfit.common.exception.BadRequestException;
import com.jobfit.skill.Skill;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Service;

/**
 * Apache PDFBox based resume parser: extracts plain text from a PDF and detects known skills from the
 * {@code skills} taxonomy using case-insensitive, word-boundary regular expressions.
 *
 * <p>Skill names containing space-separated alternatives (e.g. {@code "HTML5 / CSS3"}, {@code "C# / .NET"}) are split into
 * aliases. Boundaries are defined as "not a letter or digit" instead of {@code \b} so names ending in symbols
 * ({@code C#}, {@code Node.js}) still match, while {@code Java} does not match inside {@code JavaScript}.
 * Very short aliases (2 characters or fewer, e.g. {@code Go}) are matched case-sensitively to avoid
 * false positives on ordinary words.
 */
@Slf4j
@Service
public class PdfParserService {

    static final int MAX_PAGES = 30;
    static final int MAX_TEXT_LENGTH = 200_000;
    private static final int SHORT_ALIAS_LENGTH = 2;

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
     * Detects which taxonomy skills appear in the text.
     *
     * @param text   extracted resume text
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

    static List<String> aliases(String skillName) {
        if (skillName == null) {
            return List.of();
        }
        return Arrays.stream(skillName.split("\\s+/\\s+"))
                .map(String::trim)
                .filter(alias -> !alias.isEmpty())
                .toList();
    }

    static Pattern buildPattern(String alias) {
        String regex = "(?<![\\p{L}\\p{N}])" + Pattern.quote(alias) + "(?![\\p{L}\\p{N}])";
        int flags = alias.length() <= SHORT_ALIAS_LENGTH ? 0 : Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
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
