package com.jobfit.interview.dto;

import java.util.List;

/**
 * Result of a live availability check before booking an interview.
 */
public record ConflictCheckResponse(boolean available, List<ConflictSlot> conflicts) {
}
