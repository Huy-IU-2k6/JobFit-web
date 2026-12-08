package com.jobfit.notification;

import com.jobfit.auth.UserPrincipal;
import com.jobfit.common.ApiResponse;
import com.jobfit.common.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Real-Time Notification Center endpoints: SSE stream, paginated history, unread badge, and read receipts.
 */
@RestController
@RequestMapping("/api/v1/notifications")
@PreAuthorize("isAuthenticated()")
@RequiredArgsConstructor
@Tag(name = "Notifications", description = "SSE real-time stream (25s heartbeat), notification history and read state")
public class NotificationController {

    private final NotificationService notificationService;

    /**
     * Opens a {@code text/event-stream}. Events: {@code connected} (unread count) and {@code notification}.
     */
    @GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary = "Subscribe to real-time notifications via Server-Sent Events")
    public SseEmitter stream(@AuthenticationPrincipal UserPrincipal principal) {
        return notificationService.subscribe(principal.getId());
    }

    @GetMapping
    @Operation(summary = "List my notifications (newest first, optional unread-only filter)")
    public ResponseEntity<ApiResponse<PageResponse<NotificationResponse>>> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(defaultValue = "false") boolean unreadOnly,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Notifications retrieved successfully.",
                notificationService.list(principal.getId(), unreadOnly, page, size)));
    }

    @GetMapping("/unread-count")
    @Operation(summary = "Get my unread notification count")
    public ResponseEntity<ApiResponse<Map<String, Long>>> unreadCount(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(ApiResponse.ok("Unread count retrieved successfully.",
                Map.of("unreadCount", notificationService.unreadCount(principal.getId()))));
    }

    @PatchMapping("/{id}/read")
    @Operation(summary = "Mark one of my notifications as read")
    public ResponseEntity<ApiResponse<NotificationResponse>> markRead(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable Long id
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Notification marked as read.",
                notificationService.markRead(principal.getId(), id)));
    }

    @PatchMapping("/{id}/unread")
    @Operation(summary = "Mark one of my notifications as unread")
    public ResponseEntity<ApiResponse<NotificationResponse>> markUnread(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable Long id
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Notification marked as unread.",
                notificationService.markUnread(principal.getId(), id)));
    }

    @PatchMapping("/read-all")
    @Operation(summary = "Mark all my notifications as read")
    public ResponseEntity<ApiResponse<Map<String, Integer>>> markAllRead(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(ApiResponse.ok("All notifications marked as read.",
                Map.of("updated", notificationService.markAllRead(principal.getId()))));
    }
}
