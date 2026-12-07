package com.hungrycoders.bookkaro.catalog.entity;

import com.hungrycoders.bookkaro.contracts.catalog.SeatCategory;
import com.hungrycoders.bookkaro.common.error.BookKaroException;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * <b>Builder</b> pattern: creating a screen with 150 correctly numbered seats, categories and aisles
 * step by step, with validation at the end, instead of a constructor with 10 parameters.
 *
 * <pre>
 * Screen screen = ScreenLayoutBuilder.forVenue(venue, "Audi 1", ScreenType.IMAX)
 *         .rows(SeatCategory.CLASSIC, List.of("A", "B", "C"), 14, List.of(4, 10))   // aisle after seat 4 and 10
 *         .rows(SeatCategory.RECLINER, List.of("D"), 8, List.of(4))
 *         .build();
 * </pre>
 */
public final class ScreenLayoutBuilder {

    private static final int MAX_SEATS_PER_ROW = 40;

    private final Screen screen;
    private final Set<String> usedRows = new HashSet<>();

    private ScreenLayoutBuilder(Venue venue, String name, ScreenType type) {
        this.screen = new Screen(venue, name, type);
    }

    public static ScreenLayoutBuilder forVenue(Venue venue, String name, ScreenType type) {
        return new ScreenLayoutBuilder(venue, name, type);
    }

    public ScreenLayoutBuilder rows(SeatCategory category, List<String> rowLabels, int seatsPerRow, List<Integer> aisleAfter) {
        if (seatsPerRow < 1 || seatsPerRow > MAX_SEATS_PER_ROW) {
            throw BookKaroException.badRequest("seatsPerRow must be between 1 and " + MAX_SEATS_PER_ROW);
        }
        Set<Integer> aisles = aisleAfter == null ? Set.of() : Set.copyOf(aisleAfter);
        for (String label : rowLabels) {
            String row = label.trim().toUpperCase();
            if (!row.matches("[A-Z]{1,2}")) throw BookKaroException.badRequest("Invalid row label: " + label);
            if (!usedRows.add(row)) throw BookKaroException.badRequest("Row " + row + " is defined twice");
            int gridColumn = 0;
            for (int seat = 1; seat <= seatsPerRow; seat++) {
                gridColumn++;
                screen.addSeat(row, seat, gridColumn, category);
                if (aisles.contains(seat)) gridColumn++; // leave an empty column = aisle
            }
        }
        return this;
    }

    public Screen build() {
        if (screen.getSeats().isEmpty()) throw BookKaroException.badRequest("A screen needs at least one row");
        return screen;
    }
}
