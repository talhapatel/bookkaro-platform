package com.hungrycoders.bookkaro.payment.dto;

import com.hungrycoders.bookkaro.payment.entity.Payment;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

/**
 * @param checkout for hosted checkouts (Razorpay/Stripe) still awaiting the customer: what the browser needs
 *                 to open the popup or redirect. Null otherwise.
 */
public record PaymentView(long id, long bookingId, BigDecimal amount, String method, String gateway, String status,
                          String instrument, String providerReference, String failureReason, BigDecimal refundedAmount,
                          Instant createdAt, Map<String, Object> checkout) {

    public static PaymentView from(Payment p) {
        return from(p, null);
    }

    public static PaymentView from(Payment p, Map<String, Object> checkout) {
        return new PaymentView(p.getId(), p.getBookingId(), p.getAmount(), p.getMethod().name(), p.getGateway(),
                p.getStatus().name(), p.getInstrument(), p.getProviderReference(), p.getFailureReason(),
                p.getRefundedAmount(), p.getCreatedAt(), p.isAwaitingCustomer() ? checkout : null);
    }
}
