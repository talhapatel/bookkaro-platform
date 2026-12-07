package com.hungrycoders.bookkaro.common.event;

/**
 * Which Kafka topic an event goes to: ONE TOPIC PER PUBLISHING SERVICE.
 * <pre>
 *   contracts.booking.BookingConfirmed  -> "booking-events"
 *   contracts.payment.PaymentSucceeded  -> "payment-events"
 * </pre>
 * Why per service? The topic has one owner (only booking-service writes "booking-events"), and a consumer
 * subscribes only to what it needs (notification-service reads booking + payment + identity events).
 */
public final class EventTopics {

    private EventTopics() {
    }

    public static String of(Class<?> eventType) {
        return forPackage(eventType.getPackageName());
    }

    static String forPackage(String pkg) {
        int contracts = pkg.indexOf(".contracts.");
        if (contracts < 0) return "bookkaro-events";
        String service = pkg.substring(contracts + ".contracts.".length()).split("\\.")[0];
        return service + "-events";
    }
}
