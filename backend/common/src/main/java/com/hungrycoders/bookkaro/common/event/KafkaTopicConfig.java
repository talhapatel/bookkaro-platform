package com.hungrycoders.bookkaro.common.event;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;

import java.util.Arrays;

/**
 * Creates the topics this service uses at startup; existing topics are left unchanged.
 * 3 partitions so up to 3 consumer replicas can share the load. Replication factor 1 for the single-node
 * broker; use 3 on a real cluster.
 */
@Configuration
@ConditionalOnProperty(name = "bookkaro.events.transport", havingValue = "kafka")
class KafkaTopicConfig {

    @Bean
    KafkaAdmin.NewTopics bookKaroTopics(@Value("${bookkaro.events.kafka.publishes:}") String publishes,
                                        @Value("${bookkaro.events.kafka.subscribe:}") String subscribes) {
        NewTopic[] topics = Arrays.stream((publishes + "," + subscribes).split(","))
                .map(String::trim).filter(name -> !name.isEmpty()).distinct()
                .map(name -> TopicBuilder.name(name).partitions(3).replicas(1).build())
                .toArray(NewTopic[]::new);
        return new KafkaAdmin.NewTopics(topics);
    }
}
