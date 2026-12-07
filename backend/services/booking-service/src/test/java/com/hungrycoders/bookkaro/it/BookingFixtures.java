package com.hungrycoders.bookkaro.it;

import com.hungrycoders.bookkaro.booking.entity.ShowSeat;
import com.hungrycoders.bookkaro.booking.repository.ShowSeatRepository;
import com.hungrycoders.bookkaro.common.event.EventPublisher;
import com.hungrycoders.bookkaro.contracts.catalog.SeatCategory;
import com.hungrycoders.bookkaro.contracts.catalog.ShowScheduled;
import com.hungrycoders.bookkaro.contracts.catalog.ShowScheduled.SeatSpec;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.awaitility.Awaitility.await;

/**
 * Creates a show the way it really appears in booking-service: catalog-service publishes ShowScheduled and our
 * {@code ShowInventoryProjector} builds the seat inventory from it. 10 seats: row A = 5 CLASSIC (Rs 200),
 * row B = 5 PRIME (Rs 300).
 */
@TestComponent
class BookingFixtures {

    private static final AtomicLong SHOW_IDS = new AtomicLong(System.currentTimeMillis() % 1_000_000 * 100);

    private final EventPublisher events;
    private final TransactionTemplate tx;
    private final ShowSeatRepository seats;

    BookingFixtures(EventPublisher events, TransactionTemplate tx, ShowSeatRepository seats) {
        this.events = events;
        this.tx = tx;
        this.seats = seats;
    }

    ShowFixture newShow() {
        long showId = SHOW_IDS.incrementAndGet();
        List<SeatSpec> layout = new ArrayList<>();
        for (int n = 1; n <= 5; n++) {
            layout.add(new SeatSpec(showId * 100 + n, "A", n, n, SeatCategory.CLASSIC, new BigDecimal("200")));
            layout.add(new SeatSpec(showId * 100 + 10 + n, "B", n, n, SeatCategory.PRIME, new BigDecimal("300")));
        }
        LocalDateTime start = LocalDate.now().plusDays(1).atTime(18, 0);
        tx.executeWithoutResult(status -> events.publish(
                ShowScheduled.of(showId, "Movie " + showId, "Cinema " + showId, "City-" + showId, "Audi 1", start, layout)));

        // the inventory is built ASYNCHRONOUSLY from the event (outbox relay -> listener)
        await().atMost(Duration.ofSeconds(15))
                .until(() -> seats.findByShowIdOrderByRowLabelAscSeatNumberAsc(showId).size() == 10);
        List<Long> seatIds = seats.findByShowIdOrderByRowLabelAscSeatNumberAsc(showId).stream().map(ShowSeat::getId).toList();
        return new ShowFixture(showId, "Movie " + showId, seatIds);
    }

    record ShowFixture(long showId, String movieTitle, List<Long> seatIds) {
        String seats(int from, int count) {
            return seatIds.subList(from, from + count).toString();
        }
    }
}
