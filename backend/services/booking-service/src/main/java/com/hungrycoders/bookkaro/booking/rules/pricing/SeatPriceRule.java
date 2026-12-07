package com.hungrycoders.bookkaro.booking.rules.pricing;

import com.hungrycoders.bookkaro.booking.entity.ShowSeat;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/** Step 1: sum of the ticket prices (each seat carries the price of its category for this show). */
@Component
@Order(1)
class SeatPriceRule implements PricingRule {

    @Override
    public void apply(PricingContext context) {
        context.subtotal = context.seats().stream().map(ShowSeat::getPrice).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
