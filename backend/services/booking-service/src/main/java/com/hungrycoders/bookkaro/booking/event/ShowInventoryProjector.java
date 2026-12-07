package com.hungrycoders.bookkaro.booking.event;

import com.hungrycoders.bookkaro.booking.service.BookingService;
import com.hungrycoders.bookkaro.booking.entity.ShowInfo;
import com.hungrycoders.bookkaro.booking.repository.ShowInfoRepository;
import com.hungrycoders.bookkaro.booking.entity.ShowSeat;
import com.hungrycoders.bookkaro.booking.repository.ShowSeatRepository;
import com.hungrycoders.bookkaro.contracts.catalog.ShowCancelled;
import com.hungrycoders.bookkaro.contracts.catalog.ShowScheduled;
import com.hungrycoders.bookkaro.common.event.ProcessedEventStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reacts to catalog events and maintains booking's own seat inventory.
 * ("Projector" = builds a local read model from another service's events.)
 */
@Component
class ShowInventoryProjector {

    private static final Logger log = LoggerFactory.getLogger(ShowInventoryProjector.class);

    private final ShowInfoRepository showInfos;
    private final ShowSeatRepository seats;
    private final BookingService bookingService;
    private final ProcessedEventStore processed;

    ShowInventoryProjector(ShowInfoRepository showInfos, ShowSeatRepository seats, BookingService bookingService,
                           ProcessedEventStore processed) {
        this.showInfos = showInfos;
        this.seats = seats;
        this.bookingService = bookingService;
        this.processed = processed;
    }

    @EventListener
    @Transactional
    public void on(ShowScheduled event) {
        if (!processed.firstTime(event.eventId(), "booking.show-scheduled")) return; // idempotent consumer
        showInfos.save(new ShowInfo(event.showId(), event.movieTitle(), event.venueName(), event.city(),
                event.screenName(), event.startTime()));
        if (!seats.existsByShowId(event.showId())) {
            seats.saveAll(event.seats().stream()
                    .map(s -> new ShowSeat(event.showId(), s.seatId(), s.rowLabel(), s.seatNumber(), s.gridColumn(),
                            s.category(), s.price()))
                    .toList());
        }
        log.debug("Inventory ready for show {} ({} seats)", event.showId(), event.seats().size());
    }

    @EventListener
    @Transactional
    public void on(ShowCancelled event) {
        if (!processed.firstTime(event.eventId(), "booking.show-cancelled")) return;
        bookingService.cancelAllForShow(event.showId(), event.reason());
    }
}
