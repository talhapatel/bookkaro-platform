package com.hungrycoders.bookkaro.contracts.catalog;

import com.hungrycoders.bookkaro.common.event.IntegrationEvent;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Published when an admin schedules a show.
 *
 * <p>Pattern: <b>Event-Carried State Transfer</b>. The event carries EVERYTHING booking needs
 * (seats, prices, titles) so booking can build its own seat inventory without ever querying the
 * catalog database. Each service keeps its own copy of the data it needs -> no shared tables.
 */
public record ShowScheduled(UUID eventId, Instant occurredAt, long showId, String movieTitle, String venueName,
                            String city, String screenName, LocalDateTime startTime, List<SeatSpec> seats)
        implements IntegrationEvent {

    /** {@code gridColumn} = position in the row INCLUDING aisle gaps, so the UI can draw the real layout. */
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
