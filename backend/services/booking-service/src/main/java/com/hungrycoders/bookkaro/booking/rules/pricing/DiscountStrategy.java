package com.hungrycoders.bookkaro.booking.rules.pricing;

import com.hungrycoders.bookkaro.booking.entity.Coupon;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Coupon discount calculation. Sealed, so switches over it are checked for exhaustiveness. */
public sealed interface DiscountStrategy {

    BigDecimal discountOn(BigDecimal amount);

    /** Returns the strategy for a coupon. */
    static DiscountStrategy of(Coupon coupon) {
        return switch (coupon.getType()) {
            case PERCENTAGE -> new Percentage(coupon.getValue(), coupon.getMaxDiscount());
            case FLAT -> new Flat(coupon.getValue());
        };
    }

    /** e.g. 20% off, max Rs 150 */
    record Percentage(BigDecimal percent, BigDecimal cap) implements DiscountStrategy {
        @Override
        public BigDecimal discountOn(BigDecimal amount) {
            BigDecimal discount = amount.multiply(percent).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            return cap == null ? discount : discount.min(cap);
        }
    }

    /** e.g. Rs 100 off, capped at the amount */
    record Flat(BigDecimal value) implements DiscountStrategy {
        @Override
        public BigDecimal discountOn(BigDecimal amount) {
            return value.min(amount);
        }
    }
}
