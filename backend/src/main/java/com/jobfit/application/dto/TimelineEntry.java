package com.jobfit.application.dto;

import java.time.LocalDateTime;

/**
 * One step of an application's status history, reconstructed from {@code audit_logs}.
 */
public record TimelineEntry(
        String action,
        String fromStatus,
        String toStatus,
        String note,
        Long actorId,
        LocalDateTime at
) {
}
