package com.jobfit.interview;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for RFC 5545 output: UTC conversion, escaping, CRLF, line folding, and cancellation.
 */
class IcsGeneratorServiceTest {

    private static final ZoneId HCM = ZoneId.of("Asia/Ho_Chi_Minh");
    private final IcsGeneratorService service = new IcsGeneratorService(
            Clock.fixed(Instant.parse("2026-12-08T03:00:00Z"), HCM));

    private IcsGeneratorService.IcsEvent event(boolean cancelled, String description) {
        return new IcsGeneratorService.IcsEvent(12L,
                LocalDateTime.of(2026, 12, 9, 14, 0), LocalDateTime.of(2026, 12, 9, 15, 0),
                "Interview: Java Engineer - TechViet, HCMC", description,
                "https://meet.google.com/abc", "HR TechViet", "hr@techviet.vn",
                "Le Quoc Bao", "seeker@jobfit.vn", LocalDateTime.of(2026, 12, 8, 10, 0), cancelled);
    }

    @Test
    @DisplayName("Converts Vietnam wall-clock time (UTC+7) to UTC and emits a valid VEVENT")
    void generatesValidCalendar() {
        String ics = service.generate(event(false, "Round 1"));

        assertThat(ics).startsWith("BEGIN:VCALENDAR\r\n").endsWith("END:VCALENDAR\r\n");
        assertThat(ics).contains("METHOD:REQUEST\r\n", "UID:interview-12@jobfit.vn\r\n",
                "DTSTART:20261209T070000Z\r\n", "DTEND:20261209T080000Z\r\n", "DTSTAMP:20261208T030000Z\r\n",
                "STATUS:CONFIRMED\r\n", "BEGIN:VALARM", "TRIGGER:-PT30M",
                "ORGANIZER;CN=\"HR TechViet\":mailto:hr@techviet.vn");
        assertThat(ics.replace("\r\n", "")).doesNotContain("\n");
    }

    @Test
    @DisplayName("Escapes commas, semicolons, backslashes and newlines in TEXT values")
    void escapesText() {
        assertThat(IcsGeneratorService.escape("a,b;c\\d\ne")).isEqualTo("a\\,b\\;c\\\\d\\ne");
        assertThat(service.generate(event(false, "x"))).contains("SUMMARY:Interview: Java Engineer - TechViet\\, HCMC");
    }

    @Test
    @DisplayName("Folds lines longer than 75 octets without splitting UTF-8 characters")
    void foldsLongLines() {
        String ics = service.generate(event(false, "Phỏng vấn ".repeat(30)));

        for (String line : ics.split("\r\n")) {
            assertThat(line.getBytes(StandardCharsets.UTF_8).length).isLessThanOrEqualTo(75);
        }
        assertThat(ics).contains("\r\n ");
        String unfolded = ics.replace("\r\n ", "");
        assertThat(unfolded).contains("DESCRIPTION:" + "Phỏng vấn ".repeat(30).trim());
    }

    @Test
    @DisplayName("Cancelled interviews use METHOD:CANCEL and STATUS:CANCELLED without an alarm")
    void cancelledEvent() {
        String ics = service.generate(event(true, "x"));

        assertThat(ics).contains("METHOD:CANCEL\r\n", "STATUS:CANCELLED\r\n").doesNotContain("VALARM");
    }
}
