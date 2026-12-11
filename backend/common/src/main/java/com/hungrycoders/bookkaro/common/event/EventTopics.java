package com.hungrycoders.bookkaro.common.event;

/**
 * Maps an event to its Kafka topic. Each publishing service has one topic:
 * <pre>
 *   contracts.booking.BookingConfirmed  -> "booking-events"
 *   contracts.payment.PaymentSucceeded  -> "payment-events"
 * </pre>
 * Consumers subscribe only to the topics they need.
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
