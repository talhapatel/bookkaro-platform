package com.hungrycoders.bookkaro.common.observability;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Outbox health as gauges. Alert ideas:
 * <ul>
 *   <li>{@code bookkaro_outbox_events{status="PENDING"} > 100} for 5 min - the relay is stuck or the broker is down</li>
 *   <li>{@code bookkaro_outbox_events{status="DEAD"} > 0} - an event gave up after all retries; investigate</li>
 * </ul>
 */
@Component
class OutboxMetrics {

    OutboxMetrics(MeterRegistry metrics, JdbcClient db) {
        for (String status : new String[]{"PENDING", "DEAD"}) {
            Gauge.builder("bookkaro.outbox.events", db, client -> client
                            .sql("select count(*) from platform.outbox_event where status = :s")
                            .param("s", status).query(Long.class).single())
                    .tag("status", status)
                    .description("Outbox rows by status")
                    .register(metrics);
        }
    }
}
