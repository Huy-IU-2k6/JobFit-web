package com.jobfit.notification;

import com.jobfit.common.HtmlSanitizer;
import com.jobfit.common.PageResponse;
import com.jobfit.common.PaginationUtils;
import com.jobfit.common.exception.ResourceNotFoundException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Real-time notification center: persists notifications and pushes them over SSE.
 *
 * <p>Notifications are written inside the caller's business transaction (so a rolled-back status change
 * never leaves an orphan notification) and are pushed to the browser only <em>after commit</em>.
 */
@Service
@RequiredArgsConstructor
public class NotificationService {

    static final String EVENT_NOTIFICATION = "notification";
    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of("createdAt", "id");
    private static final int MAX_TITLE_LENGTH = 200;

    private final NotificationRepository notificationRepository;
    private final SseNotificationService sseNotificationService;
    private final Clock clock;

    /**
     * Persists a notification for a user and streams it live after the current transaction commits.
     *
     * @param userId        recipient
     * @param type          notification category
     * @param title         short title (truncated to 200 characters)
     * @param message       body text (HTML stripped)
     * @param referenceType related entity type (e.g. {@code APPLICATION}, {@code INTERVIEW}), nullable
     * @param referenceId   related entity ID, nullable
     * @return the persisted notification
     */
    @Transactional
    public NotificationResponse notify(
            Long userId,
            NotificationType type,
            String title,
            String message,
            String referenceType,
            Long referenceId
    ) {
        String safeTitle = HtmlSanitizer.sanitizePlainText(title);
        if (safeTitle.length() > MAX_TITLE_LENGTH) {
            safeTitle = safeTitle.substring(0, MAX_TITLE_LENGTH);
        }
        Notification saved = notificationRepository.save(Notification.builder()
                .userId(userId)
                .type(type)
                .title(safeTitle)
                .message(HtmlSanitizer.sanitizePlainText(message))
                .referenceType(referenceType)
                .referenceId(referenceId)
                .read(false)
                .createdAt(LocalDateTime.now(clock))
                .build());
        NotificationResponse response = NotificationResponse.from(saved);
        AfterCommit.run(() -> sseNotificationService.sendToUser(userId, EVENT_NOTIFICATION, response));
        return response;
    }

    /**
     * Opens the SSE stream for the authenticated user.
     */
    @Transactional(readOnly = true)
    public SseEmitter subscribe(Long userId) {
        return sseNotificationService.subscribe(userId, notificationRepository.countByUserIdAndReadFalse(userId));
    }

    /**
     * Lists the user's notifications newest-first with optional unread-only filtering.
     */
    @Transactional(readOnly = true)
    public PageResponse<NotificationResponse> list(Long userId, boolean unreadOnly, int page, int size) {
        Pageable pageable = PaginationUtils.buildPageable(
                page, size, null, ALLOWED_SORT_FIELDS, Sort.by(Sort.Direction.DESC, "createdAt", "id"));
        Page<Notification> result = unreadOnly
                ? notificationRepository.findByUserIdAndRead(userId, false, pageable)
                : notificationRepository.findByUserId(userId, pageable);
        return PageResponse.from(result.map(NotificationResponse::from));
    }

    @Transactional(readOnly = true)
    public long unreadCount(Long userId) {
        return notificationRepository.countByUserIdAndReadFalse(userId);
    }

    /**
     * Marks one notification as read. Notifications of other users are reported as not found
     * so IDs cannot be probed (anti-IDOR).
     */
    @Transactional
    public NotificationResponse markRead(Long userId, Long notificationId) {
        Notification notification = notificationRepository.findByIdAndUserId(notificationId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Notification", notificationId));
        notification.setRead(true);
        return NotificationResponse.from(notification);
    }

    /**
     * Marks one notification as unread again (e.g. to keep it as a reminder). Anti-IDOR like {@link #markRead}.
     */
    @Transactional
    public NotificationResponse markUnread(Long userId, Long notificationId) {
        Notification notification = notificationRepository.findByIdAndUserId(notificationId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Notification", notificationId));
        notification.setRead(false);
        return NotificationResponse.from(notification);
    }

    /**
     * Marks all unread notifications of the user as read.
     *
     * @return number of notifications updated
     */
    @Transactional
    public int markAllRead(Long userId) {
        return notificationRepository.markAllRead(userId);
    }
}
