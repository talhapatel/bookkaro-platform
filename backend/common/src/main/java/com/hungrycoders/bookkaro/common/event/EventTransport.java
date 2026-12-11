package com.hungrycoders.bookkaro.common.event;

/**
 * Delivers stored events to consumers. Selected by {@code bookkaro.events.transport}:
 * <ul>
 *   <li>{@code in-process}: Spring application events in the same JVM (tests)</li>
 *   <li>{@code kafka}: Kafka (Docker and Kubernetes)</li>
 * </ul>
 */
public interface EventTransport {

    void send(String eventType, String key, String payload, IntegrationEvent event) throws Exception;
}
