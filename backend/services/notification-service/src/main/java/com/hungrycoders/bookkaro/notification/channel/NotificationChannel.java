package com.hungrycoders.bookkaro.notification.channel;

/**
 * <b>Strategy</b>: one way of delivering a message. Adding WhatsApp or push notifications = one new class.
 * Real adapters would call SES/SendGrid (email), Twilio/MSG91 (SMS), FCM (push).
 */
public interface NotificationChannel {

    String name();

    void send(Message message);
}
