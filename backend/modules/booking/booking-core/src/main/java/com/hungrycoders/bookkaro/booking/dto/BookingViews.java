package com.hungrycoders.bookkaro.booking.dto;

import com.hungrycoders.bookkaro.booking.entity.Booking;
import com.hungrycoders.bookkaro.booking.entity.Coupon;
import com.hungrycoders.bookkaro.booking.rules.pricing.PriceBreakdown;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** Response models of the booking module (JSON contract for the UI). */
public final class BookingViews {

    private BookingViews() {
    }

    public record BookingView(long id, String bookingRef, String status, String statusReason, long showId,
                              String movieTitle, String venueName, String screenName, LocalDateTime showTime,
                              List<SeatLine> seats, PriceBreakdown price, Instant holdExpiresAt,
                              Instant confirmedAt, Instant cancelledAt, BigDecimal refundAmount, Instant createdAt) {

        public static BookingView from(Booking b) {
            var seats = b.getSeats().stream()
                    .map(s -> new SeatLine(s.getLabel(), s.getCategory().name(), s.getPrice()))
                    .toList();
            var price = new PriceBreakdown(b.getSubtotal(), b.getConvenienceFee(), b.getTax(), b.getDiscount(),
                    b.getTotal(), b.getCouponCode(), null);
            return new BookingView(b.getId(), b.getBookingRef(), b.getStatus().name(), b.getStatusReason(),
                    b.getShowId(), b.getMovieTitle(), b.getVenueName(), b.getScreenName(), b.getShowTime(), seats,
                    price, b.getHoldExpiresAt(), b.getConfirmedAt(), b.getCancelledAt(), b.getRefundAmount(),
                    b.getCreatedAt());
        }
    }

    public record SeatLine(String label, String category, BigDecimal price) {
    }

    /** Everything the seat-selection screen needs in ONE call. */
    public record SeatMapView(long showId, String movieTitle, String venueName, String screenName,
                              LocalDateTime startTime, boolean bookable, int maxColumns, Map<String, BigDecimal> prices,
                              List<SeatRow> rows) {
    }

    public record SeatRow(String label, String category, List<SeatCell> seats) {
    }

    public record SeatCell(long id, String label, int number, int column, String category, BigDecimal price,
                           String status) {
    }

    public record OfferView(String code, String description, String type, BigDecimal value, BigDecimal maxDiscount,
                            BigDecimal minOrderAmount, LocalDate validUntil) {
        public static OfferView from(Coupon c) {
            return new OfferView(c.getCode(), c.getDescription(), c.getType().name(), c.getValue(),
                    c.getMaxDiscount(), c.getMinOrderAmount(), c.getValidUntil());
        }
    }

    public record BookingStats(long confirmed, long pending, long cancelled, long expired, BigDecimal revenue) {
    }
}
