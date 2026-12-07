package com.hungrycoders.bookkaro.catalog.entity;

import com.hungrycoders.bookkaro.contracts.catalog.SeatCategory;
import com.hungrycoders.bookkaro.common.domain.BaseEntity;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * An auditorium. Screen is the <b>Aggregate Root</b> for its seats: seats are only created through
 * the screen ({@link ScreenLayoutBuilder}) and saved with it (cascade ALL).
 */
@Entity
@Table(name = "screen", schema = "catalog")
public class Screen extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "venue_id", foreignKey = @ForeignKey(name = "fk_screen_venue"))
    private Venue venue;

    @Column(nullable = false, length = 60)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "screen_type", nullable = false, length = 20)
    private ScreenType screenType;

    @OneToMany(mappedBy = "screen", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("rowLabel asc, seatNumber asc")
    private List<Seat> seats = new ArrayList<>();

    protected Screen() {
    }

    Screen(Venue venue, String name, ScreenType screenType) {
        this.venue = venue;
        this.name = name;
        this.screenType = screenType;
    }

    void addSeat(String row, int number, int gridColumn, SeatCategory category) {
        seats.add(new Seat(this, row, number, gridColumn, category));
    }

    public Set<SeatCategory> categories() {
        Set<SeatCategory> categories = EnumSet.noneOf(SeatCategory.class);
        seats.forEach(seat -> categories.add(seat.getCategory()));
        return categories;
    }

    public Venue getVenue() { return venue; }
    public String getName() { return name; }
    public ScreenType getScreenType() { return screenType; }
    public List<Seat> getSeats() { return seats; }
}
