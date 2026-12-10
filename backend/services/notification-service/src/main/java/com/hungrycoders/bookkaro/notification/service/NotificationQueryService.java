package com.hungrycoders.bookkaro.notification.service;

import com.hungrycoders.bookkaro.common.error.BookKaroException;
import com.hungrycoders.bookkaro.notification.entity.Notification;
import com.hungrycoders.bookkaro.notification.repository.NotificationRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

@Service
public class NotificationQueryService {

    private final NotificationRepository notifications;
    private final Clock clock;

    NotificationQueryService(NotificationRepository notifications, Clock clock) {
        this.notifications = notifications;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Inbox inbox(long userId) {
        var items = notifications.findByUserIdOrderByCreatedAtDesc(userId, PageRequest.of(0, 30)).stream()
                .map(NotificationView::from).toList();
        return new Inbox(notifications.countByUserIdAndReadAtIsNull(userId), items);
    }

    @Transactional
    public void markRead(long userId, long id) {
        notifications.findByIdAndUserId(id, userId)
                .orElseThrow(() -> BookKaroException.notFound("Notification", id))
                .markRead(clock.instant());
    }

    public record Inbox(long unread, List<NotificationView> items) {
    }

    public record NotificationView(long id, String type, String title, String body, Instant createdAt, boolean read) {
        public static NotificationView from(Notification n) {
            return new NotificationView(n.getId(), n.getType(), n.getTitle(), n.getBody(), n.getCreatedAt(),
                    n.getReadAt() != null);
        }
    }
}
