package com.hungrycoders.bookkaro.booking.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * Booking's OWN small copy of show data (a "local read model"), filled from catalog events.
 * Lets booking answer "has the show started?" or print the movie title on a ticket without
 * calling the catalog. Trade-off: eventual consistency (the copy can lag by a second).
 */
@Entity
@Table(name = "show_info", schema = "booking")
public class ShowInfo {

    @Id
    @Column(name = "show_id")
    private Long showId;

    @Column(name = "movie_title", nullable = false, length = 150)
    private String movieTitle;

    @Column(name = "venue_name", nullable = false, length = 120)
    private String venueName;

    @Column(nullable = false, length = 60)
    private String city;

    @Column(name = "screen_name", nullable = false, length = 60)
    private String screenName;

    @Column(name = "start_time", nullable = false)
    private LocalDateTime startTime;

    @Column(nullable = false)
    private boolean cancelled;

    protected ShowInfo() {
    }

    public ShowInfo(long showId, String movieTitle, String venueName, String city, String screenName,
                    LocalDateTime startTime) {
        this.showId = showId;
        this.movieTitle = movieTitle;
        this.venueName = venueName;
        this.city = city;
        this.screenName = screenName;
        this.startTime = startTime;
    }

    public void markCancelled() {
        cancelled = true;
    }

    public boolean isBookable(LocalDateTime now) {
        return !cancelled && startTime.isAfter(now);
    }

    public Long getShowId() { return showId; }
    public String getMovieTitle() { return movieTitle; }
    public String getVenueName() { return venueName; }
    public String getCity() { return city; }
    public String getScreenName() { return screenName; }
    public LocalDateTime getStartTime() { return startTime; }
    public boolean isCancelled() { return cancelled; }
}
