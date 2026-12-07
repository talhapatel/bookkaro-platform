package com.hungrycoders.bookkaro.payment.entity;

import com.hungrycoders.bookkaro.common.domain.BaseEntity;
import com.hungrycoders.bookkaro.common.error.BookKaroException;
import com.hungrycoders.bookkaro.contracts.payment.PaymentMethod;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;

/** One payment attempt. A booking can have several attempts (card declined, then UPI succeeded). */
@Entity
@Table(name = "payment", schema = "payment")
public class Payment extends BaseEntity {

    @Column(name = "booking_id", nullable = false)
    private long bookingId;

    @Column(name = "user_id", nullable = false)
    private long userId;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private PaymentMethod method;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private PaymentStatus status = PaymentStatus.INITIATED;

    @Column(nullable = false, length = 30)
    private String gateway;

    /** Masked instrument for receipts: "VISA **** 1111" or "success@bookkaro". Never the full card number! */
    @Column(name = "instrument", length = 60)
    private String instrument;

    @Column(name = "provider_reference", length = 60)
    private String providerReference;

    /** Razorpay order id / Stripe checkout session id for hosted checkouts. */
    @Column(name = "provider_order_id", length = 100)
    private String providerOrderId;

    /** JSON the browser needs to (re)open the hosted checkout. */
    @Column(name = "checkout_params", columnDefinition = "text")
    private String checkoutParams;

    @Column(name = "failure_reason", length = 200)
    private String failureReason;

    @Column(name = "refunded_amount", precision = 10, scale = 2)
    private BigDecimal refundedAmount;

    @Version
    private long version;

    protected Payment() {
    }

    public Payment(long bookingId, long userId, BigDecimal amount, PaymentMethod method, String gateway,
                   String instrument) {
        this.bookingId = bookingId;
        this.userId = userId;
        this.amount = amount;
        this.method = method;
        this.gateway = gateway;
        this.instrument = instrument;
    }

    public void awaitCustomer(String providerOrderId, String checkoutParamsJson) {
        require(PaymentStatus.INITIATED);
        this.providerOrderId = providerOrderId;
        this.checkoutParams = checkoutParamsJson;
    }

    public boolean isAwaitingCustomer() {
        return getStatus() == PaymentStatus.INITIATED && providerOrderId != null;
    }

    public void succeeded(String providerReference) {
        require(PaymentStatus.INITIATED);
        this.status = PaymentStatus.SUCCEEDED;
        this.providerReference = providerReference;
    }

    public void failed(String reason) {
        require(PaymentStatus.INITIATED);
        this.status = PaymentStatus.FAILED;
        this.failureReason = reason == null ? null : reason.substring(0, Math.min(reason.length(), 200));
    }

    public void refunded(BigDecimal refund) {
        require(PaymentStatus.SUCCEEDED);
        if (refund.compareTo(amount) > 0) throw BookKaroException.badRequest("Refund exceeds payment amount");
        this.status = PaymentStatus.REFUNDED;
        this.refundedAmount = refund;
    }

    private void require(PaymentStatus expected) {
        if (status != expected) {
            throw BookKaroException.conflict("Payment " + getId() + " is " + status + ", expected " + expected);
        }
    }

    public long getBookingId() { return bookingId; }
    public long getUserId() { return userId; }
    public BigDecimal getAmount() { return amount; }
    public PaymentMethod getMethod() { return method; }
    public PaymentStatus getStatus() { return status; }
    public String getGateway() { return gateway; }
    public String getInstrument() { return instrument; }
    public String getProviderReference() { return providerReference; }
    public String getFailureReason() { return failureReason; }
    public String getProviderOrderId() { return providerOrderId; }
    public String getCheckoutParams() { return checkoutParams; }
    public BigDecimal getRefundedAmount() { return refundedAmount; }
}
