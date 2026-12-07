package com.hungrycoders.bookkaro.booking.rules.refund;

import java.math.BigDecimal;

public record RefundQuote(boolean cancellable, int percent, BigDecimal amount, String message) {
}
