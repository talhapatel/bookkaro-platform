package com.hungrycoders.bookkaro.notification.channel;

/** A rendered message, ready to send on any channel. */
public record Message(long userId, String email, String phone, String type, String title, String body) {
}
