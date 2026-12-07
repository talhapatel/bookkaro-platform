package com.hungrycoders.bookkaro.catalog.entity;

import com.hungrycoders.bookkaro.contracts.catalog.SeatCategory;
import com.hungrycoders.bookkaro.common.error.BookKaroException;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ScreenLayoutBuilderTest {

    private final Venue venue = new Venue(new City("Pune", "Maharashtra"), "Test", "Road", List.of());

    @Test
    void buildsSeatsWithAisleGaps() {
        Screen screen = ScreenLayoutBuilder.forVenue(venue, "Audi 1", ScreenType.STANDARD)
                .rows(SeatCategory.CLASSIC, List.of("A", "B"), 6, List.of(3))
                .rows(SeatCategory.RECLINER, List.of("C"), 4, List.of())
                .build();

        assertThat(screen.getSeats()).hasSize(16);
        // seat 4 sits after the aisle -> grid column 5
        var a4 = screen.getSeats().stream().filter(s -> s.label().equals("A4")).findFirst().orElseThrow();
        assertThat(a4.getGridColumn()).isEqualTo(5);
        assertThat(screen.categories()).containsExactlyInAnyOrder(SeatCategory.CLASSIC, SeatCategory.RECLINER);
    }

    @Test
    void rejectsDuplicateRows() {
        var builder = ScreenLayoutBuilder.forVenue(venue, "Audi 1", ScreenType.STANDARD)
                .rows(SeatCategory.CLASSIC, List.of("A"), 5, List.of());

        assertThatThrownBy(() -> builder.rows(SeatCategory.PRIME, List.of("a"), 5, List.of()))
                .isInstanceOf(BookKaroException.class)
                .hasMessageContaining("defined twice");
    }

    @Test
    void emptyScreenIsInvalid() {
        assertThatThrownBy(() -> ScreenLayoutBuilder.forVenue(venue, "X", ScreenType.IMAX).build())
                .isInstanceOf(BookKaroException.class);
    }
}
