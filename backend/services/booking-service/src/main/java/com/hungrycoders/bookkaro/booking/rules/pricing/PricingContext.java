package com.hungrycoders.bookkaro.booking.rules.pricing;

import com.hungrycoders.bookkaro.booking.entity.Coupon;
import com.hungrycoders.bookkaro.booking.entity.ShowSeat;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/** The "bill being built" that flows through each {@link PricingRule}. */
public class PricingContext {

    private final List<ShowSeat> seats;
    private final Coupon coupon;          // may be null
    private final String requestedCoupon; // what the user typed, may be null
    BigDecimal subtotal = BigDecimal.ZERO;
    BigDecimal convenienceFee = BigDecimal.ZERO;
    BigDecimal tax = BigDecimal.ZERO;
    BigDecimal discount = BigDecimal.ZERO;
    String appliedCoupon;
    String couponMessage;

    public PricingContext(List<ShowSeat> seats, Coupon coupon, String requestedCoupon) {
        this.seats = List.copyOf(seats);
        this.coupon = coupon;
        this.requestedCoupon = requestedCoupon;
    }

    public List<ShowSeat> seats() { return seats; }
    public Coupon coupon() { return coupon; }
    public String requestedCoupon() { return requestedCoupon; }

    PriceBreakdown toBreakdown() {
        BigDecimal total = subtotal.add(convenienceFee).add(tax).subtract(discount).max(BigDecimal.ZERO);
        return new PriceBreakdown(money(subtotal), money(convenienceFee), money(tax), money(discount), money(total),
                appliedCoupon, couponMessage);
    }

    static BigDecimal money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }
}
