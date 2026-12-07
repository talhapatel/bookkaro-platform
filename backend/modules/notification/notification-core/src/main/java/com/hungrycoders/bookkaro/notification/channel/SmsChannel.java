package com.hungrycoders.bookkaro.notification.channel;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
class SmsChannel implements NotificationChannel {

    private static final Logger log = LoggerFactory.getLogger(SmsChannel.class);

    @Override
    public String name() {
        return "sms";
    }

    @Override
    public void send(Message message) {
        if (message.phone() == null || message.phone().isBlank()) return;
        String text = message.title() + ": " + message.body();
        log.info("[SMS to {}] {}", message.phone(), text.length() > 160 ? text.substring(0, 157) + "..." : text);
    }
}
