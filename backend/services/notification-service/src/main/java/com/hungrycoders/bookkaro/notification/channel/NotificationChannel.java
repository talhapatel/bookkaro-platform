package com.hungrycoders.bookkaro.notification.channel;

/** A delivery channel (email, SMS, ...). Real implementations would call e.g. SES, Twilio or FCM. */
public interface NotificationChannel {

    String name();

    void send(Message message);
}
