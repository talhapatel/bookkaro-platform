package com.hungrycoders.bookkaro.notification.controller;

import com.hungrycoders.bookkaro.common.security.AuthenticatedUser;
import com.hungrycoders.bookkaro.notification.service.NotificationQueryService;
import com.hungrycoders.bookkaro.notification.service.NotificationQueryService.Inbox;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/notifications")
class NotificationController {

    private final NotificationQueryService notifications;

    NotificationController(NotificationQueryService notifications) {
        this.notifications = notifications;
    }

    @GetMapping
    Inbox inbox(@AuthenticationPrincipal AuthenticatedUser user) {
        return notifications.inbox(user.id());
    }

    @PostMapping("/{id}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void markRead(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id) {
        notifications.markRead(user.id(), id);
    }
}
