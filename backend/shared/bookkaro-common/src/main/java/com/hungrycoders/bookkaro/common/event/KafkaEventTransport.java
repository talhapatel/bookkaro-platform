package com.hungrycoders.bookkaro.common.event;

import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

/**
 * Publishes events to Kafka. One topic for all BookKaro events keeps the demo simple;
 * the event type travels in a header so consumers know how to deserialize the JSON.
 *
 * <p>Real-world variants: one topic per aggregate ("booking-events"), Avro/Protobuf + Schema Registry.
 */
@Component
@ConditionalOnProperty(name = "bookkaro.events.transport", havingValue = "kafka")
class KafkaEventTransport implements EventTransport {

    static final String TYPE_HEADER = "bk-event-type";

    private final KafkaTemplate<String, String> kafka;
    private final String topic;

    KafkaEventTransport(KafkaTemplate<String, String> kafka, @Value("${bookkaro.events.kafka.topic}") String topic) {
        this.kafka = kafka;
        this.topic = topic;
    }

    @Override
    public void send(String eventType, String key, String payload, IntegrationEvent event) throws Exception {
        var record = new ProducerRecord<>(topic, key, payload);
        record.headers().add(TYPE_HEADER, eventType.getBytes(StandardCharsets.UTF_8));
        // Wait for the broker ack: only then may the outbox row be marked as published.
        kafka.send(record).get(5, TimeUnit.SECONDS);
    }
}
