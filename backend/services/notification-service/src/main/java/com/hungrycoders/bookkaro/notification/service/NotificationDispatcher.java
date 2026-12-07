package com.hungrycoders.bookkaro.notification.service;

import com.hungrycoders.bookkaro.contracts.identity.UserDirectory;
import com.hungrycoders.bookkaro.notification.channel.Message;
import com.hungrycoders.bookkaro.notification.channel.NotificationChannel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;

/** Looks up the recipient once and fans the message out to every channel. */
@Component
public class NotificationDispatcher {

    private static final Logger log = LoggerFactory.getLogger(NotificationDispatcher.class);

    private final UserDirectory users;
    private final List<NotificationChannel> channels;

    NotificationDispatcher(UserDirectory users, List<NotificationChannel> channels) {
        this.users = users;
        this.channels = channels;
    }

    public void send(long userId, String type, String title, String body) {
        var user = users.findById(userId);
        if (user.isEmpty()) {
            log.warn("Skipping {} notification: user {} not found", type, userId);
            return;
        }
        var message = new Message(userId, user.get().email(), user.get().phone(), type, title, body);
        channels.forEach(channel -> channel.send(message));
    }
}
