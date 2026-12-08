package com.jobfit.interview;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Generates RFC 5545 iCalendar ({@code .ics}) files for interviews.
 *
 * <p>Times are emitted in UTC ({@code ...Z}) so every calendar client (Google, Outlook, Apple) shows them
 * correctly in the user's own time zone. Text values are escaped ({@code \\ ; , \n}) and lines are folded at
 * 75 octets with CRLF line endings as required by the RFC. The UID is stable per interview, and SEQUENCE grows
 * with every reschedule so clients update the existing event instead of duplicating it.
 */
@Service
@RequiredArgsConstructor
public class IcsGeneratorService {

    private static final DateTimeFormatter UTC_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'");
    private static final String CRLF = "\r\n";
    private static final int MAX_LINE_OCTETS = 75;
    private static final LocalDateTime SEQUENCE_EPOCH = LocalDateTime.of(2026, 1, 1, 0, 0);

    private final Clock clock;

    /**
     * Builds the calendar for one interview.
     *
     * @param event interview event details
     * @return iCalendar text with CRLF line endings
     */
    public String generate(IcsEvent event) {
        ZoneId zone = clock.getZone();
        boolean cancelled = event.cancelled();
        StringBuilder ics = new StringBuilder();
        line(ics, "BEGIN:VCALENDAR");
        line(ics, "VERSION:2.0");
        line(ics, "PRODID:-//JobFit//Interview Scheduler//EN");
        line(ics, "CALSCALE:GREGORIAN");
        line(ics, "METHOD:" + (cancelled ? "CANCEL" : "REQUEST"));
        line(ics, "BEGIN:VEVENT");
        line(ics, "UID:interview-" + event.interviewId() + "@jobfit.vn");
        line(ics, "DTSTAMP:" + toUtc(LocalDateTime.now(clock), zone));
        line(ics, "DTSTART:" + toUtc(event.start(), zone));
        line(ics, "DTEND:" + toUtc(event.end(), zone));
        line(ics, "SEQUENCE:" + sequence(event.lastModified()));
        line(ics, "STATUS:" + (cancelled ? "CANCELLED" : "CONFIRMED"));
        line(ics, "SUMMARY:" + escape(event.summary()));
        line(ics, "DESCRIPTION:" + escape(event.description()));
        line(ics, "LOCATION:" + escape(event.location()));
        if (event.organizerEmail() != null && !event.organizerEmail().isBlank()) {
            line(ics, "ORGANIZER;CN=" + escapeParam(event.organizerName()) + ":mailto:" + event.organizerEmail());
        }
        if (event.attendeeEmail() != null && !event.attendeeEmail().isBlank()) {
            line(ics, "ATTENDEE;CN=" + escapeParam(event.attendeeName())
                    + ";ROLE=REQ-PARTICIPANT;PARTSTAT=NEEDS-ACTION;RSVP=TRUE:mailto:" + event.attendeeEmail());
        }
        if (!cancelled) {
            line(ics, "BEGIN:VALARM");
            line(ics, "ACTION:DISPLAY");
            line(ics, "DESCRIPTION:" + escape("Reminder: " + event.summary()));
            line(ics, "TRIGGER:-PT30M");
            line(ics, "END:VALARM");
        }
        line(ics, "END:VEVENT");
        line(ics, "END:VCALENDAR");
        return ics.toString();
    }

    static String toUtc(LocalDateTime localDateTime, ZoneId zone) {
        return localDateTime.atZone(zone).withZoneSameInstant(ZoneOffset.UTC).format(UTC_FORMAT);
    }

    static int sequence(LocalDateTime lastModified) {
        if (lastModified == null || lastModified.isBefore(SEQUENCE_EPOCH)) {
            return 0;
        }
        return (int) Duration.between(SEQUENCE_EPOCH, lastModified).toMinutes();
    }

    /**
     * Escapes TEXT values per RFC 5545 section 3.3.11.
     */
    static String escape(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\")
                .replace(";", "\\;")
                .replace(",", "\\,")
                .replace("\r\n", "\\n")
                .replace("\n", "\\n")
                .replace("\r", "\\n");
    }

    private static String escapeParam(String value) {
        String safe = value == null ? "" : value.replace("\"", "'").replaceAll("[\\r\\n]", " ");
        return "\"" + safe + "\"";
    }

    /**
     * Appends a content line folded at 75 octets (continuation lines start with a single space),
     * never splitting a multi-byte UTF-8 character.
     */
    static void line(StringBuilder out, String content) {
        int octets = 0;
        int limit = MAX_LINE_OCTETS;
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < content.length(); ) {
            int codePoint = content.codePointAt(i);
            String ch = new String(Character.toChars(codePoint));
            int size = ch.getBytes(StandardCharsets.UTF_8).length;
            if (octets + size > limit) {
                out.append(current).append(CRLF).append(' ');
                current.setLength(0);
                octets = 0;
                limit = MAX_LINE_OCTETS - 1;
            }
            current.append(ch);
            octets += size;
            i += Character.charCount(codePoint);
        }
        out.append(current).append(CRLF);
    }

    /**
     * Data needed to render an interview as a calendar event.
     */
    public record IcsEvent(
            Long interviewId,
            LocalDateTime start,
            LocalDateTime end,
            String summary,
            String description,
            String location,
            String organizerName,
            String organizerEmail,
            String attendeeName,
            String attendeeEmail,
            LocalDateTime lastModified,
            boolean cancelled
    ) {
    }
}
