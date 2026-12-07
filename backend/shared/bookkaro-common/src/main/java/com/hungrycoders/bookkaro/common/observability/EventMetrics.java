package com.hungrycoders.bookkaro.common.observability;

import com.hungrycoders.bookkaro.common.event.IntegrationEvent;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Business metrics for free: every integration event delivered to this instance is counted by type.
 * In Grafana: {@code sum by (type) (rate(bookkaro_events_delivered_total[5m]))} shows bookings confirmed,
 * payments failed, refunds issued ... per second. A sudden drop of BookingConfirmed = an incident.
 */
@Component
class EventMetrics {

    private final MeterRegistry metrics;

    EventMetrics(MeterRegistry metrics) {
        this.metrics = metrics;
    }

    @EventListener
    public void on(IntegrationEvent event) {
        metrics.counter("bookkaro.events.delivered", "type", event.getClass().getSimpleName()).increment();
    }
}
