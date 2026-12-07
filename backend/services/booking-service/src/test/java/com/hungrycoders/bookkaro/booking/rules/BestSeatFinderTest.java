package com.hungrycoders.bookkaro.booking.rules;

import com.hungrycoders.bookkaro.booking.entity.SeatStatus;
import com.hungrycoders.bookkaro.booking.entity.ShowSeat;
import com.hungrycoders.bookkaro.contracts.catalog.SeatCategory;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class BestSeatFinderTest {

    private static final Instant NOW = Instant.parse("2026-12-07T10:00:00Z");

    /** Rows A-E (A nearest the screen), 10 seats each, an aisle between seat 5 and 6 (grid column 6 is empty). */
    private final List<ShowSeat> hall = buildHall();

    @Test
    void picksSeatsTogetherInTheSweetSpotRowNearTheCentre() {
        var block = BestSeatFinder.find(hall, 2, SeatCategory.PRIME, NOW).orElseThrow();

        assertThat(block).extracting(ShowSeat::label).containsExactly("D4", "D5");
    }

    @Test
    void neverSplitsAGroupAcrossTheAisle() {
        var block = BestSeatFinder.find(hall, 6, SeatCategory.PRIME, NOW);

        assertThat(block).isEmpty(); // only 5 seats on each side of the aisle
    }

    @Test
    void skipsBookedSeats() {
        hall.stream().filter(s -> s.getRowLabel().equals("D")).forEach(BestSeatFinderTest::markBooked);

        var block = BestSeatFinder.find(hall, 2, SeatCategory.PRIME, NOW).orElseThrow();

        assertThat(block).extracting(ShowSeat::getRowLabel).containsOnly("C");
    }

    @Test
    void withoutACategoryFallsBackToAnotherTierWhenPrimeIsFull() {
        hall.stream().filter(s -> s.getCategory() == SeatCategory.PRIME).forEach(BestSeatFinderTest::markBooked);

        var block = BestSeatFinder.find(hall, 3, null, NOW).orElseThrow();

        assertThat(block).extracting(ShowSeat::getCategory).containsOnly(SeatCategory.CLASSIC);
    }

    private static List<ShowSeat> buildHall() {
        List<ShowSeat> seats = new ArrayList<>();
        long id = 1;
        for (String row : List.of("A", "B", "C", "D", "E")) {
            SeatCategory category = row.equals("A") || row.equals("B") ? SeatCategory.CLASSIC : SeatCategory.PRIME;
            for (int number = 1; number <= 10; number++) {
                int column = number <= 5 ? number : number + 1; // the aisle
                seats.add(new ShowSeat(1, id++, row, number, column, category, new BigDecimal("200")));
            }
        }
        return seats;
    }

    private static void markBooked(ShowSeat seat) {
        try {
            var status = ShowSeat.class.getDeclaredField("status");
            status.setAccessible(true);
            status.set(seat, SeatStatus.BOOKED);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
