package com.hungrycoders.bookkaro.booking.rules;

import com.hungrycoders.bookkaro.booking.entity.SeatStatus;
import com.hungrycoders.bookkaro.booking.entity.ShowSeat;
import com.hungrycoders.bookkaro.contracts.catalog.SeatCategory;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * "Give me the 2 best seats" - what a chatbot (or a "Best available" button) asks for.
 *
 * <p>A pure function (no database, no Spring), so it is trivial to unit test. Rules, in plain words:
 * <ol>
 *   <li>Seats must sit <b>together</b>: same row, neighbouring grid columns. An aisle is a gap in the
 *       grid columns, so a block never spans an aisle.</li>
 *   <li>The best row is about two thirds back from the screen (row A is nearest the screen).</li>
 *   <li>Within a row, the block closest to the centre wins.</li>
 *   <li>No category asked? Try PRIME first (best value), then CLASSIC, then RECLINER.</li>
 * </ol>
 */
public final class BestSeatFinder {

    private static final List<SeatCategory> DEFAULT_ORDER =
            List.of(SeatCategory.PRIME, SeatCategory.CLASSIC, SeatCategory.RECLINER);

    private BestSeatFinder() {
    }

    public static Optional<List<ShowSeat>> find(List<ShowSeat> allSeats, int count, SeatCategory category, Instant now) {
        if (count < 1 || allSeats.isEmpty()) return Optional.empty();
        List<SeatCategory> order = category == null ? DEFAULT_ORDER : List.of(category);
        Hall hall = Hall.of(allSeats);
        for (SeatCategory wanted : order) {
            var best = bestBlock(allSeats, count, wanted, now, hall);
            if (best.isPresent()) return best;
        }
        return Optional.empty();
    }

    private static Optional<List<ShowSeat>> bestBlock(List<ShowSeat> allSeats, int count, SeatCategory category,
                                                      Instant now, Hall hall) {
        Map<String, List<ShowSeat>> freeByRow = allSeats.stream()
                .filter(s -> s.getCategory() == category && s.effectiveStatus(now) == SeatStatus.AVAILABLE)
                .collect(Collectors.groupingBy(ShowSeat::getRowLabel, TreeMap::new, Collectors.toList()));

        List<ShowSeat> best = null;
        double bestScore = Double.MAX_VALUE;
        for (var row : freeByRow.entrySet()) {
            List<ShowSeat> seats = row.getValue().stream().sorted(Comparator.comparingInt(ShowSeat::getGridColumn)).toList();
            for (int start = 0; start + count <= seats.size(); start++) {
                List<ShowSeat> block = seats.subList(start, start + count);
                if (!isContiguous(block)) continue;
                double score = hall.score(row.getKey(), block);
                if (score < bestScore) {
                    bestScore = score;
                    best = new ArrayList<>(block);
                }
            }
        }
        return Optional.ofNullable(best);
    }

    private static boolean isContiguous(List<ShowSeat> block) {
        for (int i = 1; i < block.size(); i++) {
            if (block.get(i).getGridColumn() != block.get(i - 1).getGridColumn() + 1) return false;
        }
        return true;
    }

    /** Geometry of the whole screen: used to score how good a block's position is. Lower score = better. */
    private record Hall(List<String> rows, double centreColumn) {

        static Hall of(List<ShowSeat> seats) {
            List<String> rows = seats.stream().map(ShowSeat::getRowLabel).distinct()
                    .sorted(Comparator.comparingInt(String::length).thenComparing(Comparator.naturalOrder()))
                    .toList();
            int min = seats.stream().mapToInt(ShowSeat::getGridColumn).min().orElse(0);
            int max = seats.stream().mapToInt(ShowSeat::getGridColumn).max().orElse(0);
            return new Hall(rows, (min + max) / 2.0);
        }

        double score(String row, List<ShowSeat> block) {
            double idealRow = (rows.size() - 1) * 0.65;
            double rowDistance = Math.abs(rows.indexOf(row) - idealRow);
            double blockCentre = (block.getFirst().getGridColumn() + block.getLast().getGridColumn()) / 2.0;
            return rowDistance * 2 + Math.abs(blockCentre - centreColumn);
        }
    }
}
