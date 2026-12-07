package com.hungrycoders.bookkaro.notification.channel;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Logs instead of sending (no SMTP server needed to learn). Swap for a JavaMailSender adapter in production. */
@Component
class EmailChannel implements NotificationChannel {

    private static final Logger log = LoggerFactory.getLogger(EmailChannel.class);

    @Override
    public String name() {
        return "email";
    }

    @Override
    public void send(Message message) {
        if (message.email() == null) return;
        log.info("[EMAIL to {}] {} - {}", message.email(), message.title(), message.body());
    }
}
