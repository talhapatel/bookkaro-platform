package com.hungrycoders.bookkaro.booking.rules.pricing;

import com.hungrycoders.bookkaro.booking.entity.Coupon;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;

/** Step 3: apply the coupon (if any and if eligible) to the ticket subtotal. */
@Component
@Order(3)
class CouponDiscountRule implements PricingRule {

    private final Clock clock;

    CouponDiscountRule(Clock clock) {
        this.clock = clock;
    }

    @Override
    public void apply(PricingContext context) {
        if (context.requestedCoupon() == null || context.requestedCoupon().isBlank()) return;
        Coupon coupon = context.coupon();
        if (coupon == null || !coupon.isUsableOn(LocalDate.now(clock))) {
            context.couponMessage = "Coupon " + context.requestedCoupon().toUpperCase() + " is invalid or expired";
            return;
        }
        if (context.subtotal.compareTo(coupon.getMinOrderAmount()) < 0) {
            context.couponMessage = "Add tickets worth Rs " + coupon.getMinOrderAmount() + " to use " + coupon.getCode();
            return;
        }
        context.discount = DiscountStrategy.of(coupon).discountOn(context.subtotal);
        context.appliedCoupon = coupon.getCode();
        context.couponMessage = coupon.getCode() + " applied: you save Rs " + PricingContext.money(context.discount);
    }
}
