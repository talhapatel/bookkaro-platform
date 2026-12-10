package com.hungrycoders.bookkaro.notification.controller;

import com.hungrycoders.bookkaro.common.security.AuthenticatedUser;
import com.hungrycoders.bookkaro.notification.service.NotificationQueryService;
import com.hungrycoders.bookkaro.notification.service.NotificationQueryService.Inbox;
import com.hungrycoders.bookkaro.notification.service.NotificationStream;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/v1/notifications")
class NotificationController {

    private final NotificationQueryService notifications;
    private final NotificationStream stream;

    NotificationController(NotificationQueryService notifications, NotificationStream stream) {
        this.notifications = notifications;
        this.stream = stream;
    }

    @GetMapping
    Inbox inbox(@AuthenticationPrincipal AuthenticatedUser user) {
        return notifications.inbox(user.id());
    }

    /**
     * Server-Sent Events: the response never "finishes" - new notifications are written into it as they happen.
     * Content-Type text/event-stream. X-Accel-Buffering: no tells nginx not to hold the events back.
     */
    @GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    SseEmitter stream(@AuthenticationPrincipal AuthenticatedUser user, HttpServletResponse response) {
        response.setHeader("X-Accel-Buffering", "no");
        response.setHeader("Cache-Control", "no-cache");
        return stream.subscribe(user.id());
    }

    @PostMapping("/{id}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void markRead(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id) {
        notifications.markRead(user.id(), id);
    }
}
