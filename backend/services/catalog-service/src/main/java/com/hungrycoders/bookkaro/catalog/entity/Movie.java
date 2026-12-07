package com.hungrycoders.bookkaro.catalog.entity;

import com.hungrycoders.bookkaro.common.domain.BaseEntity;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.Set;

@Entity
@Table(name = "movie", schema = "catalog")
public class Movie extends BaseEntity {

    @Column(nullable = false, length = 150)
    private String title;

    @Column(length = 2000)
    private String synopsis;

    @Column(name = "duration_minutes", nullable = false)
    private int durationMinutes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 4)
    private Certificate certificate;

    @Column(name = "release_date", nullable = false)
    private LocalDate releaseDate;

    @Column(length = 100)
    private String director;

    @Column(name = "cast_members", length = 500)
    private String castMembers;

    /** Average audience rating out of 10. */
    @Column(nullable = false)
    private double rating;

    @Column(nullable = false)
    private int votes;

    /** Hex colour for the generated gradient poster - used when there is no poster image. */
    @Column(name = "poster_color", length = 7)
    private String posterColor;

    /** Optional real poster image (e.g. from TMDB). The UI falls back to the gradient if it fails to load. */
    @Column(name = "poster_url", length = 300)
    private String posterUrl;

    // @ElementCollection = a simple value list stored in a child table. EAGER is fine: always tiny.
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "movie_language", schema = "catalog", joinColumns = @JoinColumn(name = "movie_id"))
    @Column(name = "language", length = 30)
    private Set<String> languages = new LinkedHashSet<>();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "movie_genre", schema = "catalog", joinColumns = @JoinColumn(name = "movie_id"))
    @Column(name = "genre", length = 30)
    private Set<String> genres = new LinkedHashSet<>();

    /** <b>Optimistic locking</b>: two admins editing the same movie -> the second save fails instead of silently overwriting. */
    @Version
    private long version;

    protected Movie() {
    }

    public Movie(String title, String synopsis, int durationMinutes, Certificate certificate, LocalDate releaseDate,
                 String director, String castMembers, Set<String> languages, Set<String> genres, String posterColor,
                 String posterUrl) {
        update(title, synopsis, durationMinutes, certificate, releaseDate, director, castMembers, languages, genres,
                posterColor, posterUrl);
    }

    public void update(String title, String synopsis, int durationMinutes, Certificate certificate, LocalDate releaseDate,
                       String director, String castMembers, Set<String> languages, Set<String> genres, String posterColor,
                       String posterUrl) {
        this.title = title;
        this.synopsis = synopsis;
        this.durationMinutes = durationMinutes;
        this.certificate = certificate;
        this.releaseDate = releaseDate;
        this.director = director;
        this.castMembers = castMembers;
        this.languages.clear();
        this.languages.addAll(languages);
        this.genres.clear();
        this.genres.addAll(genres);
        this.posterColor = posterColor;
        this.posterUrl = posterUrl == null || posterUrl.isBlank() ? null : posterUrl.trim();
    }

    public void usePoster(String url) {
        this.posterUrl = url;
    }

    /** Add one audience rating and keep a running average. */
    public void rate(int stars) {
        rating = ((rating * votes) + stars) / (votes + 1);
        votes++;
    }

    public void seedRating(double rating, int votes) {
        this.rating = rating;
        this.votes = votes;
    }

    public boolean isPlayedIn(String language) {
        return languages.stream().anyMatch(l -> l.equalsIgnoreCase(language));
    }

    public String getTitle() { return title; }
    public String getSynopsis() { return synopsis; }
    public int getDurationMinutes() { return durationMinutes; }
    public Certificate getCertificate() { return certificate; }
    public LocalDate getReleaseDate() { return releaseDate; }
    public String getDirector() { return director; }
    public String getCastMembers() { return castMembers; }
    public double getRating() { return rating; }
    public int getVotes() { return votes; }
    public String getPosterColor() { return posterColor; }
    public String getPosterUrl() { return posterUrl; }
    public Set<String> getLanguages() { return languages; }
    public Set<String> getGenres() { return genres; }
}
