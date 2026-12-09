package com.jobfit.job;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/**
 * Pure-Java TF-IDF + Cosine Similarity engine computing full-text semantic overlap between
 * a candidate's extracted PDF resume ({@code parsed_text}, summary, skills) and open job postings
 * ({@code title}, {@code description}, skill names).
 *
 * <p>Preserves technical tokens such as {@code c++}, {@code c#}, {@code .net}, and {@code node.js}
 * while filtering high-frequency English stop words. Smooth IDF
 * {@code ln((N + 1) / (df + 1)) + 1} weights distinctive domain terms higher than generic words.
 */
@Service
public class TfIdfSimilarityService {

    // Captures tech tokens including C++, C#, .NET, Node.js, CI/CD, and standard words.
    private static final Pattern TECH_TOKEN_PATTERN =
            Pattern.compile("(?i)(?:c\\+\\+|c#|\\.net|[a-z0-9]+(?:[.#+][a-z0-9]+)*)");

    private static final Set<String> STOP_WORDS = Set.of(
            "the", "and", "for", "with", "that", "this", "from", "are", "was", "were", "will", "have",
            "has", "had", "you", "your", "our", "we", "they", "their", "them", "his", "her", "its",
            "into", "onto", "over", "under", "about", "above", "below", "between", "through", "during",
            "before", "after", "within", "without", "across", "along", "around", "such", "more", "most",
            "other", "some", "any", "all", "both", "each", "few", "many", "much", "very", "also", "just",
            "can", "could", "should", "would", "may", "might", "must", "shall", "not", "but", "yet",
            "who", "whom", "whose", "which", "what", "when", "where", "why", "how", "than", "then",
            "there", "here", "been", "being", "work", "working", "team", "teams", "role", "position",
            "company", "experience", "years", "year", "strong", "good", "skills", "skill", "ability",
            "join", "looking", "seeking", "hiring", "responsibilities", "requirements", "qualifications",
            "benefits", "including", "using", "based", "build", "building", "develop", "developing",
            "development", "software", "engineer", "engineering"
    );

    /**
     * Computes TF-IDF cosine similarity (0.0 to 1.0) between a candidate resume text and each job.
     *
     * @param candidateText combined resume text (title + summary + parsedText + skill names)
     * @param jobs          candidate open jobs to score
     * @return map of {@code jobId -> cosineSimilarity} in range {@code [0.0, 1.0]}
     */
    public Map<Long, Double> computeSimilarities(String candidateText, List<Job> jobs) {
        Map<Long, Double> scores = new HashMap<>();
        if (candidateText == null || candidateText.isBlank() || jobs == null || jobs.isEmpty()) {
            return scores;
        }

        Map<String, Integer> queryTf = termFrequencies(candidateText);
        if (queryTf.isEmpty()) {
            return scores;
        }

        Map<Long, Map<String, Integer>> jobTfs = new HashMap<>();
        Map<String, Integer> docFreq = new HashMap<>();

        // Count document frequency across all job documents plus the query resume document.
        for (String term : queryTf.keySet()) {
            docFreq.merge(term, 1, Integer::sum);
        }

        for (Job job : jobs) {
            String jobText = buildJobDocument(job);
            Map<String, Integer> tf = termFrequencies(jobText);
            jobTfs.put(job.getId(), tf);
            for (String term : tf.keySet()) {
                docFreq.merge(term, 1, Integer::sum);
            }
        }

        int totalDocs = jobs.size() + 1;
        Map<String, Double> idf = new HashMap<>(docFreq.size());
        for (Map.Entry<String, Integer> entry : docFreq.entrySet()) {
            double weight = Math.log((double) (totalDocs + 1) / (entry.getValue() + 1)) + 1.0;
            idf.put(entry.getKey(), weight);
        }

        Map<String, Double> queryVec = toTfIdfVector(queryTf, idf);
        double queryNorm = vectorNorm(queryVec);
        if (queryNorm == 0.0) {
            return scores;
        }

        for (Job job : jobs) {
            Map<String, Integer> tf = jobTfs.get(job.getId());
            if (tf == null || tf.isEmpty()) {
                scores.put(job.getId(), 0.0);
                continue;
            }
            Map<String, Double> jobVec = toTfIdfVector(tf, idf);
            double sim = cosineSimilarity(queryVec, queryNorm, jobVec);
            scores.put(job.getId(), sim);
        }
        return scores;
    }

    /**
     * Tokenizes technical text into normalized lowercase terms, filtering stop words and noise.
     */
    static List<String> tokenize(String text) {
        List<String> tokens = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return tokens;
        }
        Matcher matcher = TECH_TOKEN_PATTERN.matcher(text);
        while (matcher.find()) {
            String token = matcher.group().toLowerCase(Locale.ROOT);
            if (token.equals("c++") || token.equals("c#") || token.equals(".net") || token.equals("go")) {
                tokens.add(token);
                continue;
            }
            if (token.length() < 2 || STOP_WORDS.contains(token) || isPureNumber(token)) {
                continue;
            }
            // Normalize simple English plurals on tech nouns (e.g., "apis" -> "api", "algorithms" -> "algorithm").
            if (token.length() > 3 && token.endsWith("s") && !token.endsWith("ss") && !token.endsWith("js")) {
                token = token.substring(0, token.length() - 1);
            }
            tokens.add(token);
        }
        return tokens;
    }

    private String buildJobDocument(Job job) {
        StringBuilder sb = new StringBuilder();
        if (job.getTitle() != null) {
            // Boost job title terms 2x relative to body text.
            sb.append(job.getTitle()).append(' ').append(job.getTitle()).append(' ');
        }
        if (job.getSkills() != null) {
            for (JobSkill js : job.getSkills()) {
                if (js.getSkill() != null && js.getSkill().getName() != null) {
                    sb.append(js.getSkill().getName()).append(' ').append(js.getSkill().getName()).append(' ');
                }
            }
        }
        if (job.getDescription() != null) {
            sb.append(job.getDescription());
        }
        return sb.toString();
    }

    private Map<String, Integer> termFrequencies(String text) {
        Map<String, Integer> tf = new HashMap<>();
        for (String token : tokenize(text)) {
            tf.merge(token, 1, Integer::sum);
        }
        return tf;
    }

    private Map<String, Double> toTfIdfVector(Map<String, Integer> tf, Map<String, Double> idf) {
        Map<String, Double> vec = new HashMap<>(tf.size());
        for (Map.Entry<String, Integer> entry : tf.entrySet()) {
            // Sublinear TF scaling (1 + ln(tf)) prevents repetitive job boilerplate from dominating.
            double sublinearTf = 1.0 + Math.log(entry.getValue());
            double termIdf = idf.getOrDefault(entry.getKey(), 1.0);
            vec.put(entry.getKey(), sublinearTf * termIdf);
        }
        return vec;
    }

    private double cosineSimilarity(Map<String, Double> queryVec, double queryNorm, Map<String, Double> docVec) {
        double docNorm = vectorNorm(docVec);
        if (docNorm == 0.0) {
            return 0.0;
        }
        double dot = 0.0;
        Set<String> smaller = queryVec.size() <= docVec.size() ? queryVec.keySet() : docVec.keySet();
        for (String term : new HashSet<>(smaller)) {
            Double qv = queryVec.get(term);
            Double dv = docVec.get(term);
            if (qv != null && dv != null) {
                dot += qv * dv;
            }
        }
        return Math.max(0.0, Math.min(1.0, dot / (queryNorm * docNorm)));
    }

    private double vectorNorm(Map<String, Double> vec) {
        double sumSq = 0.0;
        for (double v : vec.values()) {
            sumSq += v * v;
        }
        return Math.sqrt(sumSq);
    }

    private static boolean isPureNumber(String token) {
        for (int i = 0; i < token.length(); i++) {
            if (!Character.isDigit(token.charAt(i))) {
                return false;
            }
        }
        return true;
    }
}
