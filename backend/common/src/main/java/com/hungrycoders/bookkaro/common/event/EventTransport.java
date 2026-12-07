package com.hungrycoders.bookkaro.common.event;

/**
 * How a stored event physically reaches its consumers.
 *
 * <p>Pattern: <b>Strategy</b>. Two interchangeable implementations:
 * <ul>
 *   <li>{@code in-process} - Spring ApplicationEvents inside this JVM (simple, great for learning/tests)</li>
 *   <li>{@code kafka} - a real message broker (how BookKaro's microservices talk in Docker and Kubernetes)</li>
 * </ul>
 * Chosen with the property {@code bookkaro.events.transport}.
 */
public interface EventTransport {

    void send(String eventType, String key, String payload, IntegrationEvent event) throws Exception;
}
