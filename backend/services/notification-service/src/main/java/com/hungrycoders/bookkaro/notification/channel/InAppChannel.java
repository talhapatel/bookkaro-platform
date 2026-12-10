package com.hungrycoders.bookkaro.notification.channel;

import com.hungrycoders.bookkaro.notification.entity.Notification;
import com.hungrycoders.bookkaro.notification.repository.NotificationRepository;
import com.hungrycoders.bookkaro.notification.service.NotificationStream.NotificationCreated;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import java.time.Clock;

/**
 * Stores the message so the UI bell can show it, and announces it inside this service so
 * {@link com.hungrycoders.bookkaro.notification.service.NotificationStream} can PUSH it to the open browser (SSE).
 */
@Component
class InAppChannel implements NotificationChannel {

    private final NotificationRepository notifications;
    private final Clock clock;
    private final ApplicationEventPublisher spring;

    InAppChannel(NotificationRepository notifications, Clock clock, ApplicationEventPublisher spring) {
        this.notifications = notifications;
        this.clock = clock;
        this.spring = spring;
    }

    @Override
    public String name() {
        return "in-app";
    }

    @Override
    public void send(Message message) {
        Notification saved = notifications.save(new Notification(message.userId(), message.type(), message.title(),
                message.body(), clock.instant()));
        spring.publishEvent(new NotificationCreated(saved));   // pushed to the browser after the transaction commits
    }
}
