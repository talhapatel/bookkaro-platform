package com.hungrycoders.bookkaro.booking.rules.pricing;

import com.hungrycoders.bookkaro.booking.entity.Coupon;
import com.hungrycoders.bookkaro.booking.entity.ShowSeat;
import org.springframework.stereotype.Component;

import java.util.List;

/** Runs all {@link PricingRule}s in order. Spring injects the list already sorted by {@code @Order}. */
@Component
public class PricingEngine {

    private final List<PricingRule> rules;

    public PricingEngine(List<PricingRule> rules) {
        this.rules = List.copyOf(rules);
    }

    public PriceBreakdown price(List<ShowSeat> seats, Coupon coupon, String requestedCoupon) {
        var context = new PricingContext(seats, coupon, requestedCoupon);
        rules.forEach(rule -> rule.apply(context));
        return context.toBreakdown();
    }
}
