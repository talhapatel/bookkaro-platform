package com.hungrycoders.bookkaro.booking.rules.pricing;

import com.hungrycoders.bookkaro.booking.entity.Coupon;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * <b>Strategy</b> pattern: different ways to compute a discount behind one interface.
 * A <b>sealed</b> interface (Java 17+) lists every allowed implementation, so a {@code switch}
 * over it is checked by the compiler.
 */
public sealed interface DiscountStrategy {

    BigDecimal discountOn(BigDecimal amount);

    /** <b>Factory method</b>: picks the right strategy for a coupon. */
    static DiscountStrategy of(Coupon coupon) {
        return switch (coupon.getType()) {
            case PERCENTAGE -> new Percentage(coupon.getValue(), coupon.getMaxDiscount());
            case FLAT -> new Flat(coupon.getValue());
        };
    }

    /** "20% off, max Rs 150" */
    record Percentage(BigDecimal percent, BigDecimal cap) implements DiscountStrategy {
        @Override
        public BigDecimal discountOn(BigDecimal amount) {
            BigDecimal discount = amount.multiply(percent).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            return cap == null ? discount : discount.min(cap);
        }
    }

    /** "Rs 100 off" (never more than the amount itself). */
    record Flat(BigDecimal value) implements DiscountStrategy {
        @Override
        public BigDecimal discountOn(BigDecimal amount) {
            return value.min(amount);
        }
    }
}
