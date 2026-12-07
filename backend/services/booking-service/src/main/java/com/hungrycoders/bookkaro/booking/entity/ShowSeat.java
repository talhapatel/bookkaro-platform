package com.hungrycoders.bookkaro.booking.entity;

import com.hungrycoders.bookkaro.contracts.catalog.SeatCategory;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * The sellable unit: "seat F7 for the 7pm show". Physical seat data (row, number, category) is COPIED
 * from the catalog event - we reference the catalog's seat only by id (no foreign key to another service's database - it is not even the same database).
 */
@Entity
@Table(name = "show_seat", schema = "booking",
        uniqueConstraints = @UniqueConstraint(name = "uk_show_seat", columnNames = {"show_id", "seat_id"}))
public class ShowSeat {

    /**
     * SEQUENCE (not IDENTITY) so Hibernate can pre-allocate ids and send INSERTs in JDBC batches:
     * scheduling one show creates ~150 rows, and batching makes that one round-trip instead of 150.
     */
    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "show_seat_seq")
    @SequenceGenerator(name = "show_seat_seq", sequenceName = "show_seat_seq", schema = "booking", allocationSize = 100)
    private Long id;

    @Column(name = "show_id", nullable = false)
    private long showId;

    @Column(name = "seat_id", nullable = false)
    private long seatId;

    @Column(name = "row_label", nullable = false, length = 3)
    private String rowLabel;

    @Column(name = "seat_number", nullable = false)
    private int seatNumber;

    @Column(name = "grid_column", nullable = false)
    private int gridColumn;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SeatCategory category;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal price;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private SeatStatus status = SeatStatus.AVAILABLE;

    @Column(name = "booking_id")
    private Long bookingId;

    @Column(name = "hold_expires_at")
    private Instant holdExpiresAt;

    protected ShowSeat() {
    }

    public ShowSeat(long showId, long seatId, String rowLabel, int seatNumber, int gridColumn, SeatCategory category,
                    BigDecimal price) {
        this.showId = showId;
        this.seatId = seatId;
        this.rowLabel = rowLabel;
        this.seatNumber = seatNumber;
        this.gridColumn = gridColumn;
        this.category = category;
        this.price = price;
    }

    /** A HELD seat whose timer ran out is effectively available, even before the sweeper runs. */
    public SeatStatus effectiveStatus(Instant now) {
        if (status == SeatStatus.HELD && holdExpiresAt != null && holdExpiresAt.isBefore(now)) {
            return SeatStatus.AVAILABLE;
        }
        return status;
    }

    public String label() {
        return rowLabel + seatNumber;
    }

    public Long getId() { return id; }
    public long getShowId() { return showId; }
    public long getSeatId() { return seatId; }
    public String getRowLabel() { return rowLabel; }
    public int getSeatNumber() { return seatNumber; }
    public int getGridColumn() { return gridColumn; }
    public SeatCategory getCategory() { return category; }
    public BigDecimal getPrice() { return price; }
    public SeatStatus getStatus() { return status; }
    public Long getBookingId() { return bookingId; }
}
