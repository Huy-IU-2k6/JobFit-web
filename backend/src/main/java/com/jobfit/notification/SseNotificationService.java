package com.jobfit.notification;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * In-memory registry of live Server-Sent Events connections keyed by user ID.
 *
 * <p>A user may hold several connections (one per browser tab, capped at {@link #MAX_CONNECTIONS_PER_USER}).
 * A comment heartbeat is written every 25 seconds so reverse proxies (Nginx) and browsers keep the stream
 * open, and broken connections are detected and evicted.
 */
@Slf4j
@Service
public class SseNotificationService {

    /** Stream timeout: the client reconnects automatically after this period. */
    static final long EMITTER_TIMEOUT_MS = 30L * 60L * 1000L;
    static final int MAX_CONNECTIONS_PER_USER = 5;

    private final Map<Long, List<SseEmitter>> emitters = new ConcurrentHashMap<>();

    /**
     * Opens a new SSE stream for the user and sends an initial {@code connected} event carrying the
     * current unread count so the bell badge is correct immediately.
     *
     * @param userId      authenticated user ID
     * @param unreadCount current number of unread notifications
     * @return the registered emitter
     */
    public SseEmitter subscribe(Long userId, long unreadCount) {
        SseEmitter emitter = new SseEmitter(EMITTER_TIMEOUT_MS);
        List<SseEmitter> userEmitters = emitters.computeIfAbsent(userId, id -> new CopyOnWriteArrayList<>());
        while (userEmitters.size() >= MAX_CONNECTIONS_PER_USER) {
            SseEmitter oldest = userEmitters.remove(0);
            oldest.complete();
        }
        userEmitters.add(emitter);

        emitter.onCompletion(() -> remove(userId, emitter));
        emitter.onTimeout(() -> {
            emitter.complete();
            remove(userId, emitter);
        });
        emitter.onError(error -> remove(userId, emitter));

        try {
            emitter.send(SseEmitter.event().name("connected").data(Map.of("unreadCount", unreadCount)));
        } catch (IOException ex) {
            remove(userId, emitter);
            emitter.completeWithError(ex);
        }
        return emitter;
    }

    /**
     * Pushes a named event to every open connection of a user. Failed connections are evicted silently.
     *
     * @param userId    recipient user ID
     * @param eventName SSE event name (e.g. {@code notification})
     * @param payload   JSON-serializable payload
     */
    public void sendToUser(Long userId, String eventName, Object payload) {
        List<SseEmitter> userEmitters = emitters.get(userId);
        if (userEmitters == null || userEmitters.isEmpty()) {
            return;
        }
        for (SseEmitter emitter : userEmitters) {
            try {
                emitter.send(SseEmitter.event().name(eventName).data(payload));
            } catch (IOException | IllegalStateException ex) {
                log.debug("Evicting broken SSE connection for user {}", userId);
                remove(userId, emitter);
            }
        }
    }

    /**
     * Writes an SSE comment heartbeat every 25 seconds to all open connections.
     */
    @Scheduled(fixedRate = 25_000L, initialDelay = 25_000L)
    public void heartbeat() {
        emitters.forEach((userId, userEmitters) -> {
            for (SseEmitter emitter : userEmitters) {
                try {
                    emitter.send(SseEmitter.event().comment("heartbeat"));
                } catch (IOException | IllegalStateException ex) {
                    remove(userId, emitter);
                }
            }
        });
    }

    /**
     * Returns the number of open connections for a user (used by tests and diagnostics).
     */
    public int connectionCount(Long userId) {
        List<SseEmitter> userEmitters = emitters.get(userId);
        return userEmitters == null ? 0 : userEmitters.size();
    }

    private void remove(Long userId, SseEmitter emitter) {
        emitters.computeIfPresent(userId, (id, list) -> {
            list.remove(emitter);
            return list.isEmpty() ? null : list;
        });
    }
}
