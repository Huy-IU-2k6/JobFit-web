package com.jobfit.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Unit tests for the SSE connection registry.
 */
class SseNotificationServiceTest {

    private final SseNotificationService service = new SseNotificationService();

    @Test
    @DisplayName("Each subscription registers a connection; the per-user cap evicts the oldest")
    void capsConnectionsPerUser() {
        for (int i = 0; i < SseNotificationService.MAX_CONNECTIONS_PER_USER + 2; i++) {
            SseEmitter emitter = service.subscribe(4L, 3);
            assertThat(emitter.getTimeout()).isEqualTo(SseNotificationService.EMITTER_TIMEOUT_MS);
        }
        assertThat(service.connectionCount(4L)).isEqualTo(SseNotificationService.MAX_CONNECTIONS_PER_USER);
        assertThat(service.connectionCount(5L)).isZero();
    }

    @Test
    @DisplayName("Sending to users without connections and heartbeats never throw")
    void sendIsSafe() {
        service.subscribe(4L, 0);
        assertThatCode(() -> {
            service.sendToUser(99L, "notification", "x");
            service.sendToUser(4L, "notification", "x");
            service.heartbeat();
        }).doesNotThrowAnyException();
    }
}
