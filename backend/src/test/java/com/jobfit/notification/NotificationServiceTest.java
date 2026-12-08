package com.jobfit.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jobfit.common.exception.ResourceNotFoundException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Unit tests for persisting notifications, live SSE push, XSS stripping, and anti-IDOR read receipts.
 */
@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    @Mock private NotificationRepository repository;
    @Mock private SseNotificationService sse;

    private NotificationService service;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-08T03:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"));
        service = new NotificationService(repository, sse, clock);
    }

    @Test
    @DisplayName("notify() persists a sanitized notification and pushes it over SSE")
    void notifyPersistsAndPushes() {
        when(repository.save(any(Notification.class))).thenAnswer(inv -> {
            Notification n = inv.getArgument(0);
            n.setId(5L);
            return n;
        });

        NotificationResponse response = service.notify(4L, NotificationType.APPLICATION_STATUS,
                "Status <script>alert(1)</script>update", "Now <b>SHORTLISTED</b>", "APPLICATION", 100L);

        assertThat(response.id()).isEqualTo(5L);
        assertThat(response.title()).isEqualTo("Status update");
        assertThat(response.message()).isEqualTo("Now SHORTLISTED");
        assertThat(response.read()).isFalse();
        assertThat(response.createdAt()).isEqualTo(LocalDateTime.of(2026, 12, 8, 10, 0));
        verify(sse).sendToUser(eq(4L), eq("notification"), eq(response));
    }

    @Test
    @DisplayName("Marking another user's notification as read returns 404")
    void markReadOfOtherUser() {
        when(repository.findByIdAndUserId(9L, 4L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.markRead(4L, 9L)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("Marking my notification as read flips the flag")
    void markRead() {
        Notification n = Notification.builder().id(9L).userId(4L).type(NotificationType.SYSTEM)
                .title("t").message("m").read(false).build();
        when(repository.findByIdAndUserId(9L, 4L)).thenReturn(Optional.of(n));

        assertThat(service.markRead(4L, 9L).read()).isTrue();
        assertThat(service.markUnread(4L, 9L).read()).isFalse();
    }
}
