package com.hungrycoders.bookkaro.it;

import com.hungrycoders.bookkaro.booking.service.BookingService;
import com.hungrycoders.bookkaro.common.error.BookKaroException;
import com.hungrycoders.bookkaro.common.error.ErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Many users request the same seat at once: exactly one succeeds and no partial holds remain. */
class SeatConcurrencyIT extends IntegrationTest {

    private static final int CUSTOMERS = 40;

    @Autowired
    BookingService bookings;

    @Autowired
    BookingFixtures fixtures;

    @Test
    void onlyOneOfManyConcurrentCustomersGetsTheSeat() throws Exception {
        var show = fixtures.newShow();
        long contested = show.seatIds().get(3);
        var winners = new AtomicInteger();
        var losers = new AtomicInteger();
        var startLine = new CountDownLatch(1);

        try (var pool = Executors.newFixedThreadPool(CUSTOMERS)) {
            List<Future<?>> attempts = new ArrayList<>();
            for (int customer = 1; customer <= CUSTOMERS; customer++) {
                long userId = 1_000_000L + customer;
                attempts.add(pool.submit(() -> {
                    startLine.await();                         // start all threads together
                    try {
                        bookings.hold(userId, show.showId(), List.of(contested), null);
                        winners.incrementAndGet();
                    } catch (BookKaroException e) {
                        assertThat(e.code()).isEqualTo(ErrorCode.SEATS_UNAVAILABLE);
                        losers.incrementAndGet();
                    }
                    return null;
                }));
            }
            startLine.countDown();
            for (Future<?> attempt : attempts) attempt.get();
        }

        assertThat(winners.get()).isEqualTo(1);
        assertThat(losers.get()).isEqualTo(CUSTOMERS - 1);
        // database: one booking, one held seat
        assertThat(db.sql("select count(*) from booking.booking where show_id = :s").param("s", show.showId())
                .query(Long.class).single()).isEqualTo(1L);
    }

    @Test
    void overlappingMultiSeatHoldsAreAllOrNothing() throws Exception {
        var show = fixtures.newShow();
        // A1+A2 held; a request for A2+A3 must fail and leave A3 available
        bookings.hold(2_000_001L, show.showId(), show.seatIds().subList(0, 2), null);
        assertThatThrownBy(() -> bookings.hold(2_000_002L, show.showId(), show.seatIds().subList(1, 3), null))
                .isInstanceOfSatisfying(BookKaroException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.SEATS_UNAVAILABLE));
        String a3Status = db.sql("select status from booking.show_seat where id = :id")
                .param("id", show.seatIds().get(2)).query(String.class).single();
        assertThat(a3Status).isEqualTo("AVAILABLE");
    }
}
