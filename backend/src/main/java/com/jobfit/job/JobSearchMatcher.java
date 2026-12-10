package com.jobfit.job;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Field-weighted, multi-term precision matcher and relevance ranker for the Public Job Board.
 *
 * <p>Solves two classic FULLTEXT search pitfalls:
 * <ol>
 *   <li>Multi-word queries such as {@code "software engineer"} require <b>all</b> meaningful tokens
 *       (AND semantics) and enforce an anti-boilerplate precision gate so non-IT roles whose
 *       corporate "About Company" section happens to mention "software" or "engineering" (e.g.
 *       {@code Intern, Supply Chain}) are never returned as false positives.</li>
 *   <li>Short or symbol-heavy technical tokens ({@code C++}, {@code C#}, {@code .NET}, {@code Go},
 *       {@code QA}, {@code AI}) that MySQL's default 3-char FULLTEXT token limit ignores are
 *       matched accurately with boundary awareness across title, skills, company, and job duties.</li>
 * </ol>
 */
@Component
public class JobSearchMatcher {

    private static final Pattern TOKEN_PATTERN =
            Pattern.compile("(?i)(?:c\\+\\+|c#|\\.net|node\\.js|vue\\.js|next\\.js|asp\\.net|ci/cd|[a-z0-9]+)");

    private static final Set<String> QUERY_STOP_WORDS = Set.of(
            "the", "and", "for", "with", "of", "in", "at", "to", "a", "an", "or", "on", "by"
    );

    // Language/short names where prefix expansion would create cross-language false positives (e.g. java -> javascript).
    private static final Set<String> EXACT_ONLY_WORDS = Set.of(
            "java", "sql", "php", "css", "html", "git", "aws", "gcp", "ios", "api", "rest", "ruby", "rust", "dart"
    );

    private static final Pattern COMPANY_DESC_HEADER = Pattern.compile(
            "(?is)^\\s*(?:company\\s+description|about\\s+(?:us|the\\s+company|[a-z0-9 &.,'-]{2,40}group))\\b"
    );

    private static final Pattern ROLE_SECTION_MARKER = Pattern.compile(
            "(?i)\\b(?:job\\s+description|your\\s+responsibilities|key\\s+responsibilities|what\\s+you(?:'ll|\\s+will)\\s+do|"
                    + "role\\s+overview|position\\s+summary|qualifications|your\\s+profile|requirements)\\b"
    );

    private static final Pattern TRAILING_COMPANY_DESC_MARKER = Pattern.compile(
            "(?i)\\bcompany\\s+description\\b"
    );

    private static final Pattern SOURCE_FOOTER_PATTERN = Pattern.compile(
            "(?is)\\s*source\\s*:.*$"
    );

    /**
     * Evaluates whether a job genuinely matches the search query and returns a field-weighted
     * relevance score. Returns {@code 0.0} when the job should be excluded.
     */
    public double scoreRelevance(Job job, String rawQuery) {
        if (job == null || rawQuery == null || rawQuery.isBlank()) {
            return 1.0;
        }

        List<String> tokens = tokenizeQuery(rawQuery);
        if (tokens.isEmpty()) {
            return 1.0;
        }

        String normalizedPhrase = normalizePhrase(rawQuery);
        String title = safeLower(job.getTitle());
        String company = (job.getCompany() != null) ? safeLower(job.getCompany().getName()) : "";
        String skillsText = buildSkillsText(job);
        String roleDescription = safeLower(extractRoleDescription(job.getDescription()));

        int titleHits = 0;
        int skillHits = 0;
        int companyHits = 0;
        int descHits = 0;
        int structuredHits = 0;

        for (String token : tokens) {
            boolean inTitle = containsToken(title, token);
            boolean inSkills = containsToken(skillsText, token);
            boolean inCompany = containsToken(company, token);
            boolean inDesc = containsToken(roleDescription, token);

            // Strict AND: every meaningful query token must appear in at least one valid field.
            if (!inTitle && !inSkills && !inCompany && !inDesc) {
                return 0.0;
            }

            if (inTitle) {
                titleHits++;
            }
            if (inSkills) {
                skillHits++;
            }
            if (inCompany) {
                companyHits++;
            }
            if (inDesc) {
                descHits++;
            }
            if (inTitle || inSkills || inCompany) {
                structuredHits++;
            }
        }

        boolean phraseInTitle = !normalizedPhrase.isBlank() && containsPhrase(title, normalizedPhrase);
        boolean phraseInSkills = !normalizedPhrase.isBlank() && containsPhrase(skillsText, normalizedPhrase);
        boolean phraseInCompany = !normalizedPhrase.isBlank() && containsPhrase(company, normalizedPhrase);
        boolean phraseInDesc = !normalizedPhrase.isBlank() && containsPhrase(roleDescription, normalizedPhrase);

        // Multi-term anti-boilerplate precision gate:
        // Prevent unrelated roles (e.g. "Intern, Supply Chain") from matching "software engineer"
        // solely because scattered words appeared independently inside generic prose.
        if (tokens.size() >= 2) {
            boolean exactPhraseMatched = phraseInTitle || phraseInSkills || phraseInCompany || phraseInDesc;
            boolean allInStructuredFields = (structuredHits == tokens.size());
            boolean anchoredInTitleOrSkills = (titleHits > 0 || skillHits > 0);
            if (!exactPhraseMatched && !allInStructuredFields && !anchoredInTitleOrSkills) {
                return 0.0;
            }
        }

        double score = 0.0;
        if (phraseInTitle) {
            score += 120.0;
            // BM25-style title length normalization: tighter title matches rank ahead of longer titles.
            double coverage = Math.min(1.0, (double) normalizedPhrase.length() / Math.max(1, title.length()));
            score += 20.0 * coverage;
        }
        if (titleHits == tokens.size()) {
            score += 85.0;
        }
        score += titleHits * 25.0;

        if (phraseInSkills) {
            score += 55.0;
        }
        score += skillHits * 30.0;

        if (phraseInCompany) {
            score += 45.0;
        }
        score += companyHits * 20.0;

        if (phraseInDesc) {
            score += 40.0;
        }
        score += descHits * 8.0;

        return score;
    }

    /**
     * Tokenizes a user search string into normalized lowercase terms, preserving technical symbols
     * ({@code c++}, {@code c#}, {@code .net}, {@code node.js}) and dropping connector stop words
     * when substantive terms are present.
     */
    public List<String> tokenizeQuery(String rawQuery) {
        if (rawQuery == null || rawQuery.isBlank()) {
            return List.of();
        }
        List<String> allTokens = new ArrayList<>();
        Matcher matcher = TOKEN_PATTERN.matcher(rawQuery);
        while (matcher.find()) {
            allTokens.add(matcher.group().toLowerCase(Locale.ROOT));
        }

        Set<String> meaningful = new LinkedHashSet<>();
        for (String token : allTokens) {
            if (!QUERY_STOP_WORDS.contains(token)) {
                meaningful.add(token);
            }
        }
        if (!meaningful.isEmpty()) {
            return new ArrayList<>(meaningful);
        }
        return new ArrayList<>(new LinkedHashSet<>(allTokens));
    }

    /**
     * Extracts the role-specific portion of a job description by removing leading corporate
     * "Company Description / About Company" boilerplate (when a dedicated Job Description or
     * Qualifications section follows) and stripping the trailing external source citation line.
     */
    public String extractRoleDescription(String description) {
        if (description == null || description.isBlank()) {
            return "";
        }
        String text = SOURCE_FOOTER_PATTERN.matcher(description).replaceFirst("").trim();
        if (COMPANY_DESC_HEADER.matcher(text).find()) {
            Matcher roleMatcher = ROLE_SECTION_MARKER.matcher(text);
            if (roleMatcher.find()) {
                text = text.substring(roleMatcher.start()).trim();
            }
        }
        Matcher trailingCompany = TRAILING_COMPANY_DESC_MARKER.matcher(text);
        if (trailingCompany.find() && trailingCompany.start() > 40) {
            text = text.substring(0, trailingCompany.start()).trim();
        }
        return text;
    }

    private String buildSkillsText(Job job) {
        if (job.getSkills() == null || job.getSkills().isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (JobSkill js : job.getSkills()) {
            if (js.getSkill() != null && js.getSkill().getName() != null) {
                sb.append(js.getSkill().getName().toLowerCase(Locale.ROOT)).append(' ');
            }
        }
        return sb.toString();
    }

    private boolean containsToken(String field, String token) {
        if (field.isEmpty() || token.isEmpty()) {
            return false;
        }
        boolean hasSpecialSymbol = token.contains("+") || token.contains("#") || token.contains(".") || token.contains("/");
        boolean exactWordOnly = hasSpecialSymbol || token.length() <= 2 || EXACT_ONLY_WORDS.contains(token);
        String quoted = Pattern.quote(token);
        String regex = exactWordOnly
                ? "(?<![a-z0-9+#.])" + quoted + "(?![a-z0-9+#])"
                : "(?<![a-z0-9])" + quoted;
        return Pattern.compile(regex).matcher(field).find();
    }

    private boolean containsPhrase(String field, String normalizedPhrase) {
        if (field.isEmpty() || normalizedPhrase.isEmpty()) {
            return false;
        }
        String[] parts = normalizedPhrase.split("\\s+");
        StringBuilder regex = new StringBuilder("(?<![a-z0-9+#.])");
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) {
                regex.append("[^a-z0-9+#.]+");
            }
            regex.append(Pattern.quote(parts[i]));
        }
        String last = parts[parts.length - 1];
        if (last.length() <= 2 || EXACT_ONLY_WORDS.contains(last)
                || last.contains("+") || last.contains("#") || last.contains(".")) {
            regex.append("(?![a-z0-9+#])");
        }
        return Pattern.compile(regex.toString()).matcher(field).find();
    }

    private String normalizePhrase(String rawQuery) {
        return String.join(" ", tokenizeQuery(rawQuery));
    }

    private String safeLower(String text) {
        return text == null ? "" : text.toLowerCase(Locale.ROOT);
    }
}
