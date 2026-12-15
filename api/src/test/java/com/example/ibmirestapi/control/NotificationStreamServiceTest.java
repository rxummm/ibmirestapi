package com.example.ibmirestapi.control;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Emitter registration, fan-out and cleanup without a servlet container.
 */
class NotificationStreamServiceTest {

    private NotificationStreamService service;
    private List<RecordingEmitter> created;

    @BeforeEach
    void setUp() {
        created = new ArrayList<>();
        service = new NotificationStreamService();
        service.useEmitterFactory(() -> {
            RecordingEmitter emitter = new RecordingEmitter();
            created.add(emitter);
            return emitter;
        });
    }

    @Test
    void registerSendsTheInitialUnreadCount() {
        service.register("user1", 3);

        assertThat(created).hasSize(1);
        assertThat(created.get(0).sent).anyMatch(part -> part.contains("event:unread"));
        assertThat(created.get(0).sent).anyMatch(part -> part.contains("count=3"));
    }

    @Test
    void changeIsPushedToEveryEmitterOfThatUserOnly() {
        RecordingEmitter first = (RecordingEmitter) service.register("USER1", 0);
        RecordingEmitter second = (RecordingEmitter) service.register("user1", 0);
        RecordingEmitter other = (RecordingEmitter) service.register("USER2", 0);
        first.sent.clear();
        second.sent.clear();
        other.sent.clear();

        service.onNotificationChanged(
                new NotificationChangedEvent("USER1", Map.of("id", "n1"), 2));

        assertThat(first.sent).anyMatch(part -> part.contains("event:unread"));
        assertThat(first.sent).anyMatch(part -> part.contains("count=2"));
        assertThat(first.sent).anyMatch(part -> part.contains("event:notification"));
        assertThat(first.sent).anyMatch(part -> part.contains("id=n1"));
        assertThat(second.sent).hasSameSizeAs(first.sent);
        assertThat(other.sent).isEmpty();
    }

    @Test
    void failedEmitterIsRemovedFromTheRegistry() {
        RecordingEmitter emitter = (RecordingEmitter) service.register("USER1", 0);
        emitter.fail = true;
        service.onNotificationChanged(
                new NotificationChangedEvent("USER1", Map.of("id", "n1"), 1));

        emitter.fail = false;
        emitter.sent.clear();
        service.onNotificationChanged(
                new NotificationChangedEvent("USER1", Map.of("id", "n2"), 1));

        assertThat(emitter.sent).isEmpty();
    }

    @Test
    void heartbeatWritesAPingComment() {
        RecordingEmitter emitter = (RecordingEmitter) service.register("USER1", 0);
        emitter.sent.clear();

        service.heartbeat();

        assertThat(emitter.sent).anyMatch(part -> part.contains(": ping"));
    }

    /** Captures the parts of an SSE event instead of writing them to a response. */
    private static final class RecordingEmitter extends SseEmitter {

        private final List<String> sent = new CopyOnWriteArrayList<>();
        private boolean fail;

        private RecordingEmitter() {
            super(NotificationStreamService.TIMEOUT_MS);
        }

        @Override
        public synchronized void send(SseEventBuilder builder) throws IOException {
            if (fail) {
                throw new IOException("emitter closed");
            }
            for (DataWithMediaType entry : builder.build()) {
                sent.add(String.valueOf(entry.getData()));
            }
        }
    }
}
