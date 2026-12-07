package com.hungrycoders.bookkaro.booking.rules.pricing;

import java.math.BigDecimal;

/** The bill shown at checkout. All amounts in rupees with 2 decimals. */
public record PriceBreakdown(BigDecimal subtotal, BigDecimal convenienceFee, BigDecimal tax, BigDecimal discount,
                             BigDecimal total, String appliedCoupon, String couponMessage) {
}
