package com.hungrycoders.bookkaro.booking.service;

import com.hungrycoders.bookkaro.booking.dto.BookingViews;
import com.hungrycoders.bookkaro.booking.dto.BookingViews.SeatCell;
import com.hungrycoders.bookkaro.booking.dto.BookingViews.SeatMapView;
import com.hungrycoders.bookkaro.booking.dto.BookingViews.SeatRow;
import com.hungrycoders.bookkaro.booking.entity.ShowInfo;
import com.hungrycoders.bookkaro.booking.repository.ShowInfoRepository;
import com.hungrycoders.bookkaro.booking.entity.ShowSeat;
import com.hungrycoders.bookkaro.booking.repository.ShowSeatRepository;
import com.hungrycoders.bookkaro.common.error.BookKaroException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Builds the seat-selection grid. Deliberately NOT cached: availability changes every second. */
@Service
public class SeatMapService {

    private final ShowSeatRepository seats;
    private final ShowInfoRepository showInfos;
    private final Clock clock;

    SeatMapService(ShowSeatRepository seats, ShowInfoRepository showInfos, Clock clock) {
        this.seats = seats;
        this.showInfos = showInfos;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public SeatMapView seatMap(long showId) {
        ShowInfo show = showInfos.findById(showId).orElseThrow(() -> BookKaroException.notFound("Show", showId));
        Instant now = clock.instant();

        Map<String, List<SeatCell>> rows = new LinkedHashMap<>();
        Map<String, String> rowCategory = new LinkedHashMap<>();
        Map<String, BigDecimal> prices = new TreeMap<>();
        int maxColumns = 0;
        for (ShowSeat s : seats.findByShowIdOrderByRowLabelAscSeatNumberAsc(showId)) {
            rows.computeIfAbsent(s.getRowLabel(), r -> new ArrayList<>())
                    .add(new SeatCell(s.getId(), s.label(), s.getSeatNumber(), s.getGridColumn(), s.getCategory().name(),
                            s.getPrice(), s.effectiveStatus(now).name()));
            rowCategory.putIfAbsent(s.getRowLabel(), s.getCategory().name());
            prices.putIfAbsent(s.getCategory().name(), s.getPrice());
            maxColumns = Math.max(maxColumns, s.getGridColumn());
        }
        // Rows sorted A..Z; label length first so "AA" comes after "Z".
        var sortedRows = rows.entrySet().stream()
                .sorted((a, b) -> a.getKey().length() != b.getKey().length()
                        ? a.getKey().length() - b.getKey().length() : a.getKey().compareTo(b.getKey()))
                .map(e -> new SeatRow(e.getKey(), rowCategory.get(e.getKey()), e.getValue()))
                .toList();
        return new SeatMapView(showId, show.getMovieTitle(), show.getVenueName(), show.getScreenName(),
                show.getStartTime(), show.isBookable(LocalDateTime.now(clock)), maxColumns, prices, sortedRows);
    }
}
