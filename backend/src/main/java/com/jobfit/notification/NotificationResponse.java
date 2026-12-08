package com.jobfit.notification;

import java.time.LocalDateTime;

/**
 * Notification payload returned by REST endpoints and pushed over the SSE stream.
 */
public record NotificationResponse(
        Long id,
        NotificationType type,
        String title,
        String message,
        String referenceType,
        Long referenceId,
        boolean read,
        LocalDateTime createdAt
) {

    /**
     * Maps a persisted {@link Notification} entity to its API representation.
     */
    public static NotificationResponse from(Notification notification) {
        return new NotificationResponse(
                notification.getId(),
                notification.getType(),
                notification.getTitle(),
                notification.getMessage(),
                notification.getReferenceType(),
                notification.getReferenceId(),
                notification.isRead(),
                notification.getCreatedAt()
        );
    }
}
