package com.hungrycoders.bookkaro.booking.rules.refund;

import com.hungrycoders.bookkaro.booking.entity.Booking;

import java.time.LocalDateTime;

/**
 * <b>Strategy</b> for "how much do we refund if the customer cancels now?".
 * Swap the bean to run a festival-season policy without touching BookingService.
 */
public interface RefundPolicy {

    RefundQuote quote(Booking booking, LocalDateTime now);
}
