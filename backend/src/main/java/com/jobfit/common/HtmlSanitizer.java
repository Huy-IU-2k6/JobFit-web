package com.jobfit.common;

import org.jsoup.Jsoup;
import org.jsoup.safety.Safelist;

/**
 * Utility for stripping unsafe HTML/XSS payloads from user-supplied text inputs using Jsoup.
 */
public final class HtmlSanitizer {

    private HtmlSanitizer() {
    }

    /**
     * Strips all HTML tags, scripts, and event handlers, returning clean trimmed plain text.
     *
     * @param input raw user input (nullable)
     * @return sanitized plain text, or {@code null} when input is {@code null}
     */
    public static String sanitizePlainText(String input) {
        if (input == null) {
            return null;
        }
        String cleaned = Jsoup.clean(input, Safelist.none());
        return cleaned.trim();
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
        return Jsoup.clean(input, Safelist.basic()).trim();
    }
}
