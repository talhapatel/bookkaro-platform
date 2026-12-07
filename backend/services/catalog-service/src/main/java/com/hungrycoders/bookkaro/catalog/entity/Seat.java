package com.hungrycoders.bookkaro.catalog.entity;

import com.hungrycoders.bookkaro.contracts.catalog.SeatCategory;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/** A PHYSICAL seat in a screen (exists once). Its sale status per show lives in booking-service. */
@Entity
@Table(name = "seat", schema = "catalog",
        uniqueConstraints = @UniqueConstraint(name = "uk_seat_position", columnNames = {"screen_id", "row_label", "seat_number"}))
public class Seat {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "screen_id", foreignKey = @ForeignKey(name = "fk_seat_screen"))
    private Screen screen;

    @Column(name = "row_label", nullable = false, length = 3)
    private String rowLabel;

    @Column(name = "seat_number", nullable = false)
    private int seatNumber;

    /** Column in the drawing grid, including aisle gaps. */
    @Column(name = "grid_column", nullable = false)
    private int gridColumn;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SeatCategory category;

    protected Seat() {
    }

    Seat(Screen screen, String rowLabel, int seatNumber, int gridColumn, SeatCategory category) {
        this.screen = screen;
        this.rowLabel = rowLabel;
        this.seatNumber = seatNumber;
        this.gridColumn = gridColumn;
        this.category = category;
    }

    public Long getId() { return id; }
    public String getRowLabel() { return rowLabel; }
    public int getSeatNumber() { return seatNumber; }
    public int getGridColumn() { return gridColumn; }
    public SeatCategory getCategory() { return category; }
    public String label() { return rowLabel + seatNumber; }
}
