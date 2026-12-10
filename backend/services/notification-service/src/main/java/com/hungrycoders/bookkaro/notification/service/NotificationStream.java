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
 * REAL-TIME notifications with Server-Sent Events (SSE).
 *
 * <p>Before: the bell asked "anything new?" every 15 seconds (polling). Now: the browser opens ONE long-lived HTTP
 * request (GET /api/v1/notifications/stream) and the server writes a line into it the moment a notification is saved:
 * <pre>
 *   event: notification
 *   data: {"id":42,"type":"BOOKING_CONFIRMED","title":"Booking confirmed - BK7X...","read":false,...}
 * </pre>
 * The whole path: booking-service -> Kafka "booking-events" -> NotificationEventHandlers -> InAppChannel saves ->
 * NotificationCreated -> HERE -> the open browser tab shows a toast and updates the bell. Usually well under a second.
 *
 * <p>Each open tab is one {@link SseEmitter}, kept in memory per user. Note: this registry lives in ONE instance.
 * With several notification-service replicas, a user connected to replica A would miss what replica B saves - the
 * usual fix is to fan out through Redis pub/sub. See docs/REALTIME_NOTIFICATIONS.md.
 */
@Component
public class NotificationStream {

    private static final Logger log = LoggerFactory.getLogger(NotificationStream.class);
    /** Reconnecting is cheap and automatic in the UI, so streams are closed after a while (frees memory of dead tabs). */
    private static final Duration STREAM_LIFETIME = Duration.ofMinutes(30);

    /** "Inside this service, a notification was saved" - published by InAppChannel. */
    public record NotificationCreated(Notification notification) {
    }

    private final Map<Long, Set<SseEmitter>> openStreams = new ConcurrentHashMap<>();

    /** Called by the controller when a browser tab connects. */
    public SseEmitter subscribe(long userId) {
        SseEmitter emitter = new SseEmitter(STREAM_LIFETIME.toMillis());
        openStreams.computeIfAbsent(userId, id -> ConcurrentHashMap.newKeySet()).add(emitter);
        Runnable remove = () -> forget(userId, emitter);
        emitter.onCompletion(remove);
        emitter.onTimeout(remove);
        emitter.onError(error -> remove.run());
        send(userId, emitter, SseEmitter.event().name("connected").data("ok"));   // the UI knows it is live
        return emitter;
    }

    /**
     * AFTER_COMMIT: push only notifications that are really saved (if the transaction rolls back, nothing is sent).
     * fallbackExecution: also works when there is no transaction.
     */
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

    /**
     * Every 25 s a comment line (": keep-alive") so proxies (nginx, Cloudflare, load balancers) don't close an idle
     * connection, and so we notice tabs that were closed without saying goodbye.
     */
    @Scheduled(fixedRate = 25_000, initialDelay = 25_000)
    void heartbeat() {
        openStreams.forEach((userId, streams) ->
                streams.forEach(emitter -> send(userId, emitter, SseEmitter.event().comment("keep-alive"))));
    }

    /** How many tabs are connected right now (handy for tests and metrics). */
    public int openStreamCount() {
        return openStreams.values().stream().mapToInt(Set::size).sum();
    }

    private void send(long userId, SseEmitter emitter, SseEmitter.SseEventBuilder event) {
        try {
            emitter.send(event);
        } catch (IOException | IllegalStateException gone) {   // tab closed / connection broken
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
