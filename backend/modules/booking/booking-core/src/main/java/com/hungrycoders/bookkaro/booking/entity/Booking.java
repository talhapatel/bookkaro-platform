package com.hungrycoders.bookkaro.booking.entity;

import com.hungrycoders.bookkaro.booking.rules.pricing.PriceBreakdown;
import com.hungrycoders.bookkaro.common.domain.BaseEntity;
import com.hungrycoders.bookkaro.common.error.BookKaroException;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Booking <b>aggregate root</b>. All state changes go through intention-revealing methods
 * ({@link #confirm}, {@link #cancel}, {@link #expire}) that enforce the state machine.
 * No public setters = no way to put a booking into an invalid state.
 */
@Entity
@Table(name = "booking", schema = "booking")
public class Booking extends BaseEntity {

    private static final String REF_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"; // no 0/O/1/I confusion
    private static final SecureRandom RANDOM = new SecureRandom();

    @Column(name = "booking_ref", nullable = false, unique = true, length = 12)
    private String bookingRef;

    @Column(name = "user_id", nullable = false)
    private long userId;

    @Column(name = "show_id", nullable = false)
    private long showId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private BookingStatus status = BookingStatus.PENDING_PAYMENT;

    // Snapshot of what was bought, so the ticket never changes even if the catalog does.
    @Column(name = "movie_title", nullable = false, length = 150)
    private String movieTitle;

    @Column(name = "venue_name", nullable = false, length = 120)
    private String venueName;

    @Column(name = "screen_name", nullable = false, length = 60)
    private String screenName;

    @Column(name = "show_time", nullable = false)
    private LocalDateTime showTime;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "booking_seat", schema = "booking", joinColumns = @JoinColumn(name = "booking_id"))
    @OrderColumn(name = "position")
    private List<BookedSeat> seats = new ArrayList<>();

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal subtotal = BigDecimal.ZERO;

    @Column(name = "convenience_fee", nullable = false, precision = 10, scale = 2)
    private BigDecimal convenienceFee = BigDecimal.ZERO;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal tax = BigDecimal.ZERO;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal discount = BigDecimal.ZERO;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal total = BigDecimal.ZERO;

    @Column(name = "coupon_code", length = 20)
    private String couponCode;

    @Column(name = "hold_expires_at", nullable = false)
    private Instant holdExpiresAt;

    @Column(name = "payment_id")
    private Long paymentId;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "refund_amount", precision = 10, scale = 2)
    private BigDecimal refundAmount;

    @Column(name = "status_reason", length = 200)
    private String statusReason;

    @Version
    private long version;

    protected Booking() {
    }

    /** Factory method: a new booking always starts as a timed hold. */
    public static Booking hold(long userId, ShowInfo show, Instant holdExpiresAt) {
        Booking booking = new Booking();
        booking.bookingRef = newReference();
        booking.userId = userId;
        booking.showId = show.getShowId();
        booking.movieTitle = show.getMovieTitle();
        booking.venueName = show.getVenueName();
        booking.screenName = show.getScreenName();
        booking.showTime = show.getStartTime();
        booking.holdExpiresAt = holdExpiresAt;
        return booking;
    }

    public void attachSeats(List<ShowSeat> heldSeats, PriceBreakdown price) {
        seats.clear();
        heldSeats.forEach(s -> seats.add(new BookedSeat(s.getId(), s.label(), s.getCategory(), s.getPrice())));
        subtotal = price.subtotal();
        convenienceFee = price.convenienceFee();
        tax = price.tax();
        discount = price.discount();
        total = price.total();
        couponCode = price.appliedCoupon();
    }

    public void confirm(long paymentId, Instant now) {
        moveTo(BookingStatus.CONFIRMED, null);
        this.paymentId = paymentId;
        this.confirmedAt = now;
    }

    public void cancel(BigDecimal refund, String reason, Instant now) {
        moveTo(BookingStatus.CANCELLED, reason);
        this.refundAmount = refund;
        this.cancelledAt = now;
    }

    public void expire() {
        moveTo(BookingStatus.EXPIRED, "Payment not completed in time");
    }

    public boolean isOwnedBy(long user) {
        return userId == user;
    }

    public List<String> seatLabels() {
        return seats.stream().map(BookedSeat::getLabel).toList();
    }

    private void moveTo(BookingStatus target, String reason) {
        if (!status.canMoveTo(target)) {
            throw BookKaroException.conflict("Booking " + bookingRef + " is " + status + " and cannot become " + target);
        }
        status = target;
        statusReason = reason;
    }

    private static String newReference() {
        var ref = new StringBuilder("BK");
        for (int i = 0; i < 8; i++) ref.append(REF_ALPHABET.charAt(RANDOM.nextInt(REF_ALPHABET.length())));
        return ref.toString();
    }

    public String getBookingRef() { return bookingRef; }
    public long getUserId() { return userId; }
    public long getShowId() { return showId; }
    public BookingStatus getStatus() { return status; }
    public String getMovieTitle() { return movieTitle; }
    public String getVenueName() { return venueName; }
    public String getScreenName() { return screenName; }
    public LocalDateTime getShowTime() { return showTime; }
    public List<BookedSeat> getSeats() { return seats; }
    public BigDecimal getSubtotal() { return subtotal; }
    public BigDecimal getConvenienceFee() { return convenienceFee; }
    public BigDecimal getTax() { return tax; }
    public BigDecimal getDiscount() { return discount; }
    public BigDecimal getTotal() { return total; }
    public String getCouponCode() { return couponCode; }
    public Instant getHoldExpiresAt() { return holdExpiresAt; }
    public Long getPaymentId() { return paymentId; }
    public Instant getConfirmedAt() { return confirmedAt; }
    public Instant getCancelledAt() { return cancelledAt; }
    public BigDecimal getRefundAmount() { return refundAmount; }
    public String getStatusReason() { return statusReason; }
}
