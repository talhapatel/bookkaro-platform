package com.hungrycoders.bookkaro.common.event;

import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

/**
 * Publishes events to Kafka: one topic per publishing service ({@link EventTopics}), the aggregate id
 * (e.g. the booking id) as the message KEY so all events of one booking land in the same partition, in order.
 * The event type travels in a header so consumers know how to deserialize the JSON.
 *
 * <p>Real-world variants: Avro/Protobuf + Schema Registry instead of JSON, to evolve contracts safely.
 */
@Component
@ConditionalOnProperty(name = "bookkaro.events.transport", havingValue = "kafka")
class KafkaEventTransport implements EventTransport {

    static final String TYPE_HEADER = "bk-event-type";

    private final KafkaTemplate<String, String> kafka;

    KafkaEventTransport(KafkaTemplate<String, String> kafka) {
        this.kafka = kafka;
    }

    @Override
    public void send(String eventType, String key, String payload, IntegrationEvent event) throws Exception {
        var record = new ProducerRecord<>(EventTopics.of(event.getClass()), key, payload);
        record.headers().add(TYPE_HEADER, eventType.getBytes(StandardCharsets.UTF_8));
        // Wait for the broker ack: only then may the outbox row be marked as published.
        kafka.send(record).get(5, TimeUnit.SECONDS);
    }
}
