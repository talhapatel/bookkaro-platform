package com.hungrycoders.bookkaro.booking.rules.refund;

import com.hungrycoders.bookkaro.booking.entity.Booking;
import com.hungrycoders.bookkaro.booking.entity.BookingStatus;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDateTime;

/**
 * BookKaro's cancellation policy (the same rules the AI assistant reads from cancellation-policy.md):
 * <ul>
 *   <li>24 hours or more before the show: 100% of the ticket price</li>
 *   <li>4 to 24 hours before: 50% of the ticket price</li>
 *   <li>less than 4 hours before: cannot be cancelled</li>
 * </ul>
 * Convenience fee and its GST are never refunded (only when the cinema cancels the show).
 */
@Component
class TieredRefundPolicy implements RefundPolicy {

    @Override
    public RefundQuote quote(Booking booking, LocalDateTime now) {
        if (booking.getStatus() == BookingStatus.PENDING_PAYMENT) {
            return new RefundQuote(true, 0, BigDecimal.ZERO, "Nothing was charged yet - the seats are simply released");
        }
        if (booking.getStatus() != BookingStatus.CONFIRMED) {
            return new RefundQuote(false, 0, BigDecimal.ZERO, "This booking is already " + booking.getStatus());
        }
        long hoursLeft = Duration.between(now, booking.getShowTime()).toHours();
        int percent = hoursLeft >= 24 ? 100 : hoursLeft >= 4 ? 50 : 0;
        if (percent == 0) {
            return new RefundQuote(false, 0, BigDecimal.ZERO, "Bookings cannot be cancelled within 4 hours of the show");
        }
        BigDecimal ticketsAfterDiscount = booking.getSubtotal().subtract(booking.getDiscount()).max(BigDecimal.ZERO);
        BigDecimal amount = ticketsAfterDiscount.multiply(BigDecimal.valueOf(percent))
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        return new RefundQuote(true, percent, amount, percent + "% of the ticket price will be refunded");
    }
}
