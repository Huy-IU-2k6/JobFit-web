package com.jobfit.job;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for the TF-IDF Cosine Similarity engine used in Hybrid Content-Based Recommendations.
 */
class TfIdfSimilarityServiceTest {

    private final TfIdfSimilarityService similarityService = new TfIdfSimilarityService();

    @Test
    @DisplayName("Ranks C++ and Spring Boot backend jobs higher than unrelated mobile/marketing roles")
    void ranksRelevantTechJobsHigher() {
        String candidateCv = """
                TECHNICAL SKILLS
                Programming Languages: C++, Java, Python, JavaScript
                Backend Development: Java Spring Boot, JSP, REST APIs
                Databases: MySQL, SQL
                Tools: Git, GitHub
                Core Concepts: Object-Oriented Programming, Data Structures, Algorithms
                """;

        Job cppJavaJob = Job.builder()
                .id(1L)
                .title("Backend & Systems Engineer (C++ / Java Spring Boot)")
                .description("Design high-performance REST APIs using Java Spring Boot, C++, MySQL, and strong Data Structures and Algorithms.")
                .build();
        Job unrelatedJob = Job.builder()
                .id(2L)
                .title("iOS SwiftUI Designer")
                .description("Craft animations and social media brand campaigns in Figma, Swift, and Objective-C for iPhone.")
                .build();

        Map<Long, Double> scores = similarityService.computeSimilarities(candidateCv, List.of(cppJavaJob, unrelatedJob));

        assertThat(scores.get(1L)).isGreaterThan(scores.get(2L));
        assertThat(scores.get(1L)).isGreaterThan(0.25);
        assertThat(scores.get(2L)).isLessThan(0.10);
    }

    @Test
    @DisplayName("Tokenizer preserves technical symbols (c++, c#, .net) and strips generic stop words")
    void preservesTechTokens() {
        List<String> tokens = TfIdfSimilarityService.tokenize("Experienced with C++, C#, .NET, REST APIs, and the team");

        assertThat(tokens).contains("c++", "c#", ".net", "rest", "api");
        assertThat(tokens).doesNotContain("the", "and", "with", "team");
    }

    @Test
    @DisplayName("Handles blank resume text or empty job list safely")
    void handlesEmptyInputsSafely() {
        assertThat(similarityService.computeSimilarities("", List.of())).isEmpty();
        assertThat(similarityService.computeSimilarities(null, List.of(Job.builder().id(1L).build()))).isEmpty();
    }
}
