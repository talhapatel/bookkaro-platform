package com.hungrycoders.bookkaro.common.event;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EventTopicsTest {

    @Test
    void oneTopicPerPublishingService() {
        assertThat(EventTopics.forPackage("com.hungrycoders.bookkaro.contracts.booking")).isEqualTo("booking-events");
        assertThat(EventTopics.forPackage("com.hungrycoders.bookkaro.contracts.payment")).isEqualTo("payment-events");
        assertThat(EventTopics.of(String.class)).isEqualTo("bookkaro-events");   // not a contract -> fallback topic
    }
}
