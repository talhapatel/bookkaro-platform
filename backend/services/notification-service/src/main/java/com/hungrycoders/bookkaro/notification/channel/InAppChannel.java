package com.hungrycoders.bookkaro.notification.channel;

import com.hungrycoders.bookkaro.notification.entity.Notification;
import com.hungrycoders.bookkaro.notification.repository.NotificationRepository;
import org.springframework.stereotype.Component;

import java.time.Clock;

/** Stores the message so the UI bell can show it. */
@Component
class InAppChannel implements NotificationChannel {

    private final NotificationRepository notifications;
    private final Clock clock;

    InAppChannel(NotificationRepository notifications, Clock clock) {
        this.notifications = notifications;
        this.clock = clock;
    }

    @Override
    public String name() {
        return "in-app";
    }

    @Override
    public void send(Message message) {
        notifications.save(new Notification(message.userId(), message.type(), message.title(), message.body(),
                clock.instant()));
    }
}
