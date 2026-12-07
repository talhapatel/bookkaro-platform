package com.hungrycoders.bookkaro.booking.rules.pricing;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/** Step 2: per-ticket convenience fee + 18% GST on that fee (how Indian ticketing sites charge). */
@Component
@Order(2)
class ConvenienceFeeRule implements PricingRule {

    private static final BigDecimal GST_RATE = new BigDecimal("0.18");

    private final BigDecimal feePerTicket;

    ConvenienceFeeRule(@Value("${bookkaro.booking.convenience-fee-per-ticket:30}") BigDecimal feePerTicket) {
        this.feePerTicket = feePerTicket;
    }

    @Override
    public void apply(PricingContext context) {
        context.convenienceFee = feePerTicket.multiply(BigDecimal.valueOf(context.seats().size()));
        context.tax = context.convenienceFee.multiply(GST_RATE);
    }
}
