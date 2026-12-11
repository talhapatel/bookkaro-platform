package com.hungrycoders.bookkaro.booking.rules.refund;

import com.hungrycoders.bookkaro.booking.entity.Booking;

import java.time.LocalDateTime;

/** Decides the refund for a cancellation. Replace the bean to change the policy. */
public interface RefundPolicy {

    RefundQuote quote(Booking booking, LocalDateTime now);
}
