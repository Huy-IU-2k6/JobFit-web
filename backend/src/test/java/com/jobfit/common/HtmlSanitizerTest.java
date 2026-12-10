package com.jobfit.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

/**
 * Unit tests for Jsoup XSS sanitization and {@link PageResponse} statistics calculation.
 */
class HtmlSanitizerTest {

    @Test
    @DisplayName("sanitizePlainText strips script tags and inline event handlers")
    void stripsXssPayloads() {
        String dirty = "<script>alert('xss')</script><b>Nguyen</b> <img src=x onerror=alert(1)>An";
        String cleaned = HtmlSanitizer.sanitizePlainText(dirty);

        assertThat(cleaned).isEqualTo("Nguyen An");
        assertThat(cleaned).doesNotContain("<script>", "onerror", "alert");
    }

    @Test
    @DisplayName("sanitizePlainText handles null safely")
    void handlesNull() {
        assertThat(HtmlSanitizer.sanitizePlainText(null)).isNull();
    }

    @Test
    @DisplayName("sanitizePlainText preserves line breaks, headings, and bullet formatting while stripping XSS")
    void preservesMultilineFormatting() {
        String raw = "## Key Responsibilities\r\n- Build C++ & Java services<script>alert(1)</script>\n- Write unit tests\n\n**Benefits**\nCompetitive salary";
        String cleaned = HtmlSanitizer.sanitizePlainText(raw);

        assertThat(cleaned).isEqualTo(
                "## Key Responsibilities\n- Build C++ & Java services\n- Write unit tests\n\n**Benefits**\nCompetitive salary"
        );
        assertThat(cleaned).doesNotContain("<script>", "alert");
    }

    @Test
    @DisplayName("PageResponse computes accurate 1-based from/to bounds for populated and empty pages")
    void computesPageBounds() {
        PageImpl<String> secondPage = new PageImpl<>(
                List.of("a", "b", "c"),
                PageRequest.of(1, 20),
                23
        );
        PageResponse<String> response = PageResponse.from(secondPage);
        assertThat(response.getFrom()).isEqualTo(21);
        assertThat(response.getTo()).isEqualTo(23);
        assertThat(response.getTotalElements()).isEqualTo(23);
        assertThat(response.getTotalPages()).isEqualTo(2);

        PageResponse<String> empty = PageResponse.from(new PageImpl<>(List.of(), PageRequest.of(0, 20), 0));
        assertThat(empty.getFrom()).isZero();
        assertThat(empty.getTo()).isZero();
    }
}
