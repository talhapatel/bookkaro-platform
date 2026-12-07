package com.hungrycoders.bookkaro.booking.entity;

import com.hungrycoders.bookkaro.contracts.catalog.SeatCategory;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

import java.math.BigDecimal;

/** Value object: a seat as it appears on the ticket (snapshot, never changes after booking). */
@Embeddable
public class BookedSeat {

    @Column(name = "show_seat_id", nullable = false)
    private long showSeatId;

    @Column(nullable = false, length = 6)
    private String label;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SeatCategory category;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal price;

    protected BookedSeat() {
    }

    public BookedSeat(long showSeatId, String label, SeatCategory category, BigDecimal price) {
        this.showSeatId = showSeatId;
        this.label = label;
        this.category = category;
        this.price = price;
    }

    public long getShowSeatId() { return showSeatId; }
    public String getLabel() { return label; }
    public SeatCategory getCategory() { return category; }
    public BigDecimal getPrice() { return price; }
}
