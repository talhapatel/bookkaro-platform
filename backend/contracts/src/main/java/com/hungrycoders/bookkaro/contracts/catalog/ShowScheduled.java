package com.hungrycoders.bookkaro.contracts.catalog;

import com.hungrycoders.bookkaro.common.event.IntegrationEvent;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Published when a show is scheduled. Carries the seats, prices and titles booking-service needs to build its
 * seat inventory without querying catalog-service.
 */
public record ShowScheduled(UUID eventId, Instant occurredAt, long showId, String movieTitle, String venueName,
                            String city, String screenName, LocalDateTime startTime, List<SeatSpec> seats)
        implements IntegrationEvent {

    /** {@code gridColumn} is the position in the row including aisle gaps, used by the UI to draw the layout. */
    public record SeatSpec(long seatId, String rowLabel, int seatNumber, int gridColumn, SeatCategory category,
                           BigDecimal price) {
    }

    public static ShowScheduled of(long showId, String movieTitle, String venueName, String city, String screenName,
                                   LocalDateTime startTime, List<SeatSpec> seats) {
        return new ShowScheduled(UUID.randomUUID(), Instant.now(), showId, movieTitle, venueName, city, screenName,
                startTime, List.copyOf(seats));
    }

    @Override
    public String aggregateKey() {
        return "show-" + showId;
    }
}
