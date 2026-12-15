package com.example.ibmirestapi.control;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;

/**
 * Registry of open Server-Sent Events connections, one set of emitters per
 * user. Notifications are pushed from {@link NotificationChangedEvent}s so the
 * notification writer never depends on the SSE transport.
 */
@Slf4j
@Service
public class NotificationStreamService {

    static final long TIMEOUT_MS = 30L * 60L * 1000L;

    private final Map<String, List<SseEmitter>> emitters = new ConcurrentHashMap<>();
    private Supplier<SseEmitter> emitterFactory = () -> new SseEmitter(TIMEOUT_MS);

    /** Test seam: replace the emitter so sends can be inspected without a servlet container. */
    void useEmitterFactory(Supplier<SseEmitter> factory) {
        this.emitterFactory = factory;
    }

    /**
     * Registers a new stream for the user and immediately sends the current
     * unread count. The emitter is removed on completion, timeout or error.
     */
    public SseEmitter register(String username, long unreadCount) {
        String user = normalize(username);
        SseEmitter emitter = emitterFactory.get();
        emitters.computeIfAbsent(user, key -> new CopyOnWriteArrayList<>()).add(emitter);

        emitter.onCompletion(() -> remove(user, emitter));
        emitter.onTimeout(() -> {
            remove(user, emitter);
            emitter.complete();
        });
        emitter.onError(error -> remove(user, emitter));

        send(emitter, user, "unread", Map.of("count", unreadCount));
        return emitter;
    }

    @EventListener
    public void onNotificationChanged(NotificationChangedEvent event) {
        List<SseEmitter> userEmitters = emitters.get(normalize(event.getUsername()));
        if (userEmitters == null) {
            return;
        }
        for (SseEmitter emitter : userEmitters) {
            send(emitter, event.getUsername(), "unread", Map.of("count", event.getUnreadCount()));
            send(emitter, event.getUsername(), "notification", event.getNotification());
        }
    }

    /** Keeps idle proxies from closing the stream. Runs every 30 seconds. */
    @Scheduled(fixedRate = 30_000)
    public void heartbeat() {
        emitters.forEach((user, userEmitters) -> {
            for (SseEmitter emitter : userEmitters) {
                try {
                    emitter.send(SseEmitter.event().comment(" ping"));
                } catch (IOException | IllegalStateException e) {
                    remove(user, emitter);
                    emitter.completeWithError(e);
                }
            }
        });
    }

    private void send(SseEmitter emitter, String username, String name, Object data) {
        try {
            emitter.send(SseEmitter.event()
                    .name(name)
                    .data(data, MediaType.APPLICATION_JSON));
        } catch (IOException | IllegalStateException e) {
            log.debug("Removing failed notification stream for {}", username);
            remove(normalize(username), emitter);
            emitter.completeWithError(e);
        }
    }

    private void remove(String username, SseEmitter emitter) {
        List<SseEmitter> userEmitters = emitters.get(username);
        if (userEmitters == null) {
            return;
        }
        userEmitters.remove(emitter);
        if (userEmitters.isEmpty()) {
            emitters.remove(username, userEmitters);
        }
    }

    private String normalize(String username) {
        return username == null ? "" : username.trim().toUpperCase(Locale.ROOT);
    }
}
