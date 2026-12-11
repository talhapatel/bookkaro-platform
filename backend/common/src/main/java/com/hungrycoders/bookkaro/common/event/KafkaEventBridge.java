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
 * Consumes Kafka records and republishes them as Spring application events, so listeners are plain
 * {@code @EventListener} methods.
 *
 * <p>Each service subscribes to the topics in {@code bookkaro.events.kafka.subscribe} with its own consumer
 * group (the service name): every service gets each event, and replicas of one service share partitions.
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
        // listener changes and the processed marker commit together; on failure Kafka redelivers
        tx.executeWithoutResult(status -> spring.publishEvent(event));
    }
}
