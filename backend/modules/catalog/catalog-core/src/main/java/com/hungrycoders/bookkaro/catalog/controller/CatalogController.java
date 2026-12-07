package com.hungrycoders.bookkaro.catalog.controller;

import com.hungrycoders.bookkaro.catalog.service.CatalogBrowseService;
import com.hungrycoders.bookkaro.catalog.dto.CatalogViews.CityView;
import com.hungrycoders.bookkaro.catalog.dto.CatalogViews.MovieCardView;
import com.hungrycoders.bookkaro.catalog.dto.CatalogViews.MovieDetailView;
import com.hungrycoders.bookkaro.catalog.dto.CatalogViews.ShowDetailView;
import com.hungrycoders.bookkaro.catalog.dto.CatalogViews.ShowtimesView;
import com.hungrycoders.bookkaro.catalog.dto.CatalogViews.VenueView;
import com.hungrycoders.bookkaro.common.web.PageResponse;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/** Public browsing API - no login needed (declared in CatalogPublicEndpoints). */
@RestController
@RequestMapping("/api/v1")
@Validated
class CatalogController {

    private final CatalogBrowseService browse;

    CatalogController(CatalogBrowseService browse) {
        this.browse = browse;
    }

    @GetMapping("/cities")
    List<CityView> cities() {
        return browse.cities();
    }

    /** GET /api/v1/movies?city=Mumbai&language=Hindi&genre=Action&q=dragon&page=0&size=12 */
    @GetMapping("/movies")
    PageResponse<MovieCardView> movies(@RequestParam(required = false) String city,
                                       @RequestParam(required = false, name = "q") String query,
                                       @RequestParam(required = false) String language,
                                       @RequestParam(required = false) String genre,
                                       @RequestParam(defaultValue = "0") @Min(0) int page,
                                       @RequestParam(defaultValue = "12") @Min(1) @Max(50) int size) {
        var pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "rating").and(Sort.by("title")));
        return browse.movies(city, query, language, genre, pageable);
    }

    @GetMapping("/movies/{id}")
    MovieDetailView movie(@PathVariable long id) {
        return browse.movie(id);
    }

    /** GET /api/v1/movies/7/showtimes?city=Pune&date=2026-12-08 */
    @GetMapping("/movies/{id}/showtimes")
    ShowtimesView showtimes(@PathVariable long id, @RequestParam String city,
                            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return browse.showtimes(id, city, date);
    }

    @GetMapping("/venues")
    List<VenueView> venues(@RequestParam String city) {
        return browse.venues(city);
    }

    @GetMapping("/shows/{id}")
    ShowDetailView show(@PathVariable long id) {
        return browse.show(id);
    }
}
