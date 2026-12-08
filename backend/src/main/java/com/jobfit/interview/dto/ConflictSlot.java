package com.jobfit.interview.dto;

import java.time.LocalDateTime;

/**
 * An existing interview that overlaps a requested slot.
 *
 * @param party who is double-booked: {@code INTERVIEWER} or {@code CANDIDATE}
 */
public record ConflictSlot(
        Long interviewId,
        String party,
        LocalDateTime scheduledStart,
        LocalDateTime scheduledEnd
) {
}
