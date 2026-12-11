package com.hungrycoders.bookkaro.booking.rules.pricing;

/**
 * A step in the price calculation. {@link PricingEngine} applies all rules in {@code @Order}; add a new
 * implementation to add a rule.
 */
public interface PricingRule {

    void apply(PricingContext context);
}
