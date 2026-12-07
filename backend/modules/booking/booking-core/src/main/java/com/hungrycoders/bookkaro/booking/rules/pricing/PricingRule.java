package com.hungrycoders.bookkaro.booking.rules.pricing;

/**
 * One step of the price calculation.
 *
 * <p>Pattern: <b>Chain of Responsibility / Pipeline</b>. The {@link PricingEngine} runs every rule in
 * {@code @Order}. Want a "weekend surcharge" or "student discount"? Add ONE new class implementing this
 * interface - no existing code changes (Open/Closed principle).
 */
public interface PricingRule {

    void apply(PricingContext context);
}
