package com.jobfit.common;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.safety.Safelist;

/**
 * Utility for stripping unsafe HTML/XSS payloads from user-supplied text inputs using Jsoup
 * while preserving intentional line breaks and paragraph formatting.
 */
public final class HtmlSanitizer {

    private static final Document.OutputSettings PRESERVE_NEWLINES =
            new Document.OutputSettings().prettyPrint(false);

    private HtmlSanitizer() {
    }

    /**
     * Strips all HTML tags, scripts, and event handlers while preserving line breaks
     * ({@code \n}) and paragraph spacing entered by users in multi-line fields such as
     * job descriptions, company profiles, cover letters, and interview feedback.
     *
     * @param input raw user input (nullable)
     * @return sanitized plain text with newlines preserved, or {@code null} when input is {@code null}
     */
    public static String sanitizePlainText(String input) {
        if (input == null) {
            return null;
        }
        String normalized = input.replace("\r\n", "\n").replace('\r', '\n');
        String cleaned = Jsoup.clean(normalized, "", Safelist.none(), PRESERVE_NEWLINES);
        return cleaned
                .replace("&amp;", "&")
                .replace("&nbsp;", " ")
                .replaceAll("[ \\t]+\\n", "\n")
                .replaceAll("\\n{3,}", "\n\n")
                .trim();
    }

    /**
     * Allows only safe basic formatting tags (bold, italic, lists, paragraphs) while removing
     * scripts, iframes, styles, and unsafe URLs.
     *
     * @param input raw rich text (nullable)
     * @return sanitized HTML string, or {@code null} when input is {@code null}
     */
    public static String sanitizeBasicHtml(String input) {
        if (input == null) {
            return null;
        }
        return Jsoup.clean(input, "", Safelist.basic(), PRESERVE_NEWLINES).trim();
    }
}
