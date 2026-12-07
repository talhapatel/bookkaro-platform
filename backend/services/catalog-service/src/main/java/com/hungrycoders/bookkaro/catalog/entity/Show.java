package com.hungrycoders.bookkaro.catalog.entity;

import com.hungrycoders.bookkaro.contracts.catalog.SeatCategory;
import com.hungrycoders.bookkaro.common.domain.BaseEntity;
import com.hungrycoders.bookkaro.common.error.BookKaroException;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.MapKeyEnumerated;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/** One screening: a movie, on a screen, at a time, with a price per seat category. */
@Entity
@Table(name = "show", schema = "catalog")
public class Show extends BaseEntity {

    public enum Status { SCHEDULED, CANCELLED }

    /** Cleaning + ads between two shows on the same screen. */
    public static final int CLEANING_MINUTES = 20;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "movie_id", foreignKey = @ForeignKey(name = "fk_show_movie"))
    private Movie movie;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "screen_id", foreignKey = @ForeignKey(name = "fk_show_screen"))
    private Screen screen;

    @Column(name = "start_time", nullable = false)
    private LocalDateTime startTime;

    @Column(name = "end_time", nullable = false)
    private LocalDateTime endTime;

    @Column(nullable = false, length = 30)
    private String language;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private ShowFormat format;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private Status status = Status.SCHEDULED;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "show_price", schema = "catalog", joinColumns = @JoinColumn(name = "show_id"))
    @MapKeyEnumerated(EnumType.STRING)
    @MapKeyColumn(name = "category", length = 20)
    @Column(name = "price", nullable = false, precision = 10, scale = 2)
    private Map<SeatCategory, BigDecimal> prices = new EnumMap<>(SeatCategory.class);

    protected Show() {
    }

    /**
     * Factory method with all the invariants of a valid show in ONE place
     * (a <b>rich domain model</b> instead of an "anemic" entity full of setters).
     */
    public static Show schedule(Movie movie, Screen screen, LocalDateTime start, String language, ShowFormat format,
                                Map<SeatCategory, BigDecimal> prices, LocalDateTime now) {
        if (!start.isAfter(now)) throw BookKaroException.badRequest("A show must start in the future");
        if (!movie.isPlayedIn(language)) {
            throw BookKaroException.badRequest(movie.getTitle() + " is not available in " + language);
        }
        for (SeatCategory category : screen.categories()) {
            BigDecimal price = prices.get(category);
            if (price == null || price.signum() <= 0) {
                throw BookKaroException.badRequest("Missing price for seat category " + category);
            }
        }
        Show show = new Show();
        show.movie = movie;
        show.screen = screen;
        show.startTime = start;
        show.endTime = start.plusMinutes(movie.getDurationMinutes() + CLEANING_MINUTES);
        show.language = language;
        show.format = format;
        show.prices.putAll(prices);
        return show;
    }

    public void cancel() {
        if (status == Status.CANCELLED) throw BookKaroException.conflict("Show is already cancelled");
        status = Status.CANCELLED;
    }

    public BigDecimal priceFor(SeatCategory category) {
        return prices.get(category);
    }

    public BigDecimal minPrice() {
        return prices.values().stream().min(BigDecimal::compareTo).orElse(BigDecimal.ZERO);
    }

    public Movie getMovie() { return movie; }
    public Screen getScreen() { return screen; }
    public LocalDateTime getStartTime() { return startTime; }
    public LocalDateTime getEndTime() { return endTime; }
    public String getLanguage() { return language; }
    public ShowFormat getFormat() { return format; }
    public Status getStatus() { return status; }
    public Map<SeatCategory, BigDecimal> getPrices() { return Collections.unmodifiableMap(prices); }
}
