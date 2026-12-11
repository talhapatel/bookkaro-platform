package com.hungrycoders.bookkaro.notification.service;

import com.hungrycoders.bookkaro.notification.entity.Notification;
import com.hungrycoders.bookkaro.notification.service.NotificationQueryService.NotificationView;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pushes notifications to open browser tabs over Server-Sent Events (GET /api/v1/notifications/stream).
 * <pre>
 *   event: notification
 *   data: {"id":42,"type":"BOOKING_CONFIRMED",...}
 * </pre>
 * Emitters are held in memory per user, so this only reaches tabs connected to this instance. Running
 * several replicas would need a fan-out (e.g. Redis pub/sub).
 */
@Component
public class NotificationStream {

    private static final Logger log = LoggerFactory.getLogger(NotificationStream.class);
    /** Streams are closed periodically; the client reconnects automatically. */
    private static final Duration STREAM_LIFETIME = Duration.ofMinutes(30);

    /** Published by InAppChannel when a notification has been stored. */
    public record NotificationCreated(Notification notification) {
    }

    private final Map<Long, Set<SseEmitter>> openStreams = new ConcurrentHashMap<>();

    public SseEmitter subscribe(long userId) {
        SseEmitter emitter = new SseEmitter(STREAM_LIFETIME.toMillis());
        openStreams.computeIfAbsent(userId, id -> ConcurrentHashMap.newKeySet()).add(emitter);
        Runnable remove = () -> forget(userId, emitter);
        emitter.onCompletion(remove);
        emitter.onTimeout(remove);
        emitter.onError(error -> remove.run());
        send(userId, emitter, SseEmitter.event().name("connected").data("ok"));
        return emitter;
    }

    /** Sent only after commit, so rolled-back notifications are never pushed. */
    @TransactionalEventListener(fallbackExecution = true)
    public void on(NotificationCreated created) {
        Notification notification = created.notification();
        var streams = openStreams.getOrDefault(notification.getUserId(), Set.of());
        NotificationView view = NotificationView.from(notification);
        for (SseEmitter emitter : streams) {
            send(notification.getUserId(), emitter, SseEmitter.event()
                    .id(String.valueOf(view.id()))
                    .name("notification")
                    .data(view));
        }
    }

    /** Keep-alive comment every 25 s so proxies keep the connection open and dead emitters are detected. */
    @Scheduled(fixedRate = 25_000, initialDelay = 25_000)
    void heartbeat() {
        openStreams.forEach((userId, streams) ->
                streams.forEach(emitter -> send(userId, emitter, SseEmitter.event().comment("keep-alive"))));
    }

    /** Number of open streams (tests, metrics). */
    public int openStreamCount() {
        return openStreams.values().stream().mapToInt(Set::size).sum();
    }

    private void send(long userId, SseEmitter emitter, SseEmitter.SseEventBuilder event) {
        try {
            emitter.send(event);
        } catch (IOException | IllegalStateException gone) {
            forget(userId, emitter);
            log.debug("Dropped SSE stream of user {}: {}", userId, gone.toString());
        }
    }

    private void forget(long userId, SseEmitter emitter) {
        openStreams.computeIfPresent(userId, (id, streams) -> {
            streams.remove(emitter);
            return streams.isEmpty() ? null : streams;
        });
    }
}
