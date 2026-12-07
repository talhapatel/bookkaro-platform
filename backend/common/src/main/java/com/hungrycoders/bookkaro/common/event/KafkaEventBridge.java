package com.hungrycoders.bookkaro.common.event;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;

/**
 * Consumes events from Kafka and re-publishes them as local Spring events.
 *
 * <p>Why? Listeners are written ONCE as plain {@code @EventListener} methods and work the same
 * with or without Kafka. Pattern: <b>Adapter</b> (Kafka record -> domain event object).
 *
 * <p>Each service subscribes only to the topics it needs ({@code bookkaro.events.kafka.subscribe}) and uses its
 * own CONSUMER GROUP (= its name): every service gets every message once, and two replicas of the same service
 * share the work (each partition is read by one replica).
 */
@Component
@ConditionalOnExpression("'${bookkaro.events.transport:in-process}' == 'kafka' and '${bookkaro.events.kafka.subscribe:}' != ''")
class KafkaEventBridge {

    private static final Logger log = LoggerFactory.getLogger(KafkaEventBridge.class);

    private final ObjectMapper json;
    private final ApplicationEventPublisher spring;
    private final TransactionTemplate tx;

    KafkaEventBridge(ObjectMapper json, ApplicationEventPublisher spring, TransactionTemplate tx) {
        this.json = json;
        this.spring = spring;
        this.tx = tx;
    }

    @KafkaListener(topics = "#{'${bookkaro.events.kafka.subscribe}'.split(',')}", groupId = "${spring.application.name}")
    void onMessage(ConsumerRecord<String, String> record) throws ClassNotFoundException {
        Header typeHeader = record.headers().lastHeader(KafkaEventTransport.TYPE_HEADER);
        if (typeHeader == null) {
            log.warn("Skipping Kafka record without type header at offset {}", record.offset());
            return;
        }
        Class<?> type = Class.forName(new String(typeHeader.value(), StandardCharsets.UTF_8));
        Object event = json.readValue(record.value(), type);
        // Listener DB work + "processed" marker commit together. A failure -> Kafka redelivers.
        tx.executeWithoutResult(status -> spring.publishEvent(event));
    }
}
