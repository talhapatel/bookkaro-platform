package com.hungrycoders.bookkaro.catalog.controller;

import com.hungrycoders.bookkaro.common.error.BookKaroException;
import com.hungrycoders.bookkaro.contracts.catalog.CatalogQueries;
import com.hungrycoders.bookkaro.contracts.catalog.CatalogQueries.MovieCard;
import com.hungrycoders.bookkaro.contracts.catalog.CatalogQueries.ShowSnapshot;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/**
 * INTERNAL API: what other services may ask the catalog (the server side of {@code CatalogClient}).
 * Only callers with a SERVICE token get in, and the API gateway never routes /internal/**.
 */
@RestController
@RequestMapping("/internal/v1/catalog")
class InternalCatalogController {

    private final CatalogQueries catalog;

    InternalCatalogController(CatalogQueries catalog) {
        this.catalog = catalog;
    }

    @GetMapping("/shows/{id}")
    ShowSnapshot show(@PathVariable long id) {
        return catalog.findShow(id).orElseThrow(() -> BookKaroException.notFound("Show", id));
    }

    @GetMapping("/shows")
    List<ShowSnapshot> shows(@RequestParam(required = false) String city, @RequestParam(required = false) Long movieId,
                             @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return catalog.findShows(emptyToNull(city), movieId, date);
    }

    @GetMapping("/movies")
    List<MovieCard> movies(@RequestParam(required = false) String city, @RequestParam(required = false) String q,
                           @RequestParam(required = false) String language, @RequestParam(required = false) String genre) {
        return catalog.searchMovies(emptyToNull(city), emptyToNull(q), emptyToNull(language), emptyToNull(genre));
    }

    @GetMapping("/cities")
    List<String> cities() {
        return catalog.cityNames();
    }

    @GetMapping("/movie-titles")
    List<String> movieTitles() {
        return catalog.movieTitles();
    }

    private static String emptyToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
