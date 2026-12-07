package com.hungrycoders.bookkaro.catalog.controller;

import com.hungrycoders.bookkaro.contracts.catalog.SeatCategory;
import com.hungrycoders.bookkaro.catalog.service.CatalogAdminService;
import com.hungrycoders.bookkaro.catalog.service.CatalogAdminService.MovieSpec;
import com.hungrycoders.bookkaro.catalog.service.CatalogAdminService.RowSpec;
import com.hungrycoders.bookkaro.catalog.dto.CatalogViews.CityView;
import com.hungrycoders.bookkaro.catalog.dto.CatalogViews.MovieCardView;
import com.hungrycoders.bookkaro.catalog.dto.CatalogViews.MovieDetailView;
import com.hungrycoders.bookkaro.catalog.dto.CatalogViews.ScreenView;
import com.hungrycoders.bookkaro.catalog.dto.CatalogViews.ShowDetailView;
import com.hungrycoders.bookkaro.catalog.dto.CatalogViews.VenueView;
import com.hungrycoders.bookkaro.catalog.entity.Certificate;
import com.hungrycoders.bookkaro.catalog.entity.ScreenType;
import com.hungrycoders.bookkaro.catalog.entity.ShowFormat;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Admin catalog management. URL prefix /api/v1/admin/** requires ROLE_ADMIN (see SecurityConfig). */
@RestController
@RequestMapping("/api/v1/admin/catalog")
class CatalogAdminController {

    private final CatalogAdminService admin;

    CatalogAdminController(CatalogAdminService admin) {
        this.admin = admin;
    }

    @PostMapping("/cities")
    @ResponseStatus(HttpStatus.CREATED)
    CityView createCity(@Valid @RequestBody CityRequest request) {
        return CityView.from(admin.createCity(request.name(), request.state()));
    }

    @PostMapping("/venues")
    @ResponseStatus(HttpStatus.CREATED)
    VenueView createVenue(@Valid @RequestBody VenueRequest request) {
        return VenueView.from(admin.createVenue(request.cityId(), request.name(), request.address(), request.amenities()));
    }

    @PostMapping("/venues/{venueId}/screens")
    @ResponseStatus(HttpStatus.CREATED)
    ScreenView createScreen(@PathVariable long venueId, @Valid @RequestBody ScreenRequest request) {
        var rows = request.rows().stream()
                .map(r -> new RowSpec(r.category(), r.labels(), r.seatsPerRow(), r.aisleAfter()))
                .toList();
        var screen = admin.createScreen(venueId, request.name(), request.screenType(), rows);
        return new ScreenView(screen.getId(), screen.getName(), screen.getScreenType().name(),
                screen.getSeats().size(), screen.categories().stream().map(Enum::name).toList());
    }

    @GetMapping("/venues/{venueId}/screens")
    List<ScreenView> screens(@PathVariable long venueId) {
        return admin.screensOf(venueId);
    }

    @GetMapping("/movies")
    List<MovieCardView> movies() {
        return admin.allMovies();
    }

    @PostMapping("/movies")
    @ResponseStatus(HttpStatus.CREATED)
    MovieDetailView createMovie(@Valid @RequestBody MovieRequest request) {
        return MovieDetailView.from(admin.createMovie(request.toSpec()));
    }

    @PutMapping("/movies/{id}/poster")
    MovieDetailView setPoster(@PathVariable long id, @Valid @RequestBody PosterRequest request) {
        return MovieDetailView.from(admin.setPoster(id, request.posterUrl()));
    }

    @PutMapping("/movies/{id}")
    MovieDetailView updateMovie(@PathVariable long id, @Valid @RequestBody MovieRequest request) {
        return MovieDetailView.from(admin.updateMovie(id, request.toSpec()));
    }

    @PostMapping("/shows")
    @ResponseStatus(HttpStatus.CREATED)
    ShowDetailView scheduleShow(@Valid @RequestBody ShowRequest request) {
        return admin.scheduleShow(request.movieId(), request.screenId(), request.startTime(), request.language(),
                request.format(), request.prices());
    }

    @PostMapping("/shows/{id}/cancel")
    ShowDetailView cancelShow(@PathVariable long id, @Valid @RequestBody CancelShowRequest request) {
        return admin.cancelShow(id, request.reason());
    }

    @GetMapping("/shows")
    List<ShowDetailView> shows(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                               @RequestParam(required = false) Long venueId) {
        return admin.showsOn(date, venueId);
    }

    record CityRequest(@NotBlank @Size(max = 60) String name, @NotBlank @Size(max = 60) String state) {
    }

    record VenueRequest(@NotNull Long cityId, @NotBlank @Size(max = 120) String name,
                        @NotBlank @Size(max = 255) String address, List<String> amenities) {
    }

    record ScreenRequest(@NotBlank @Size(max = 60) String name, @NotNull ScreenType screenType,
                         @NotEmpty List<@Valid RowRequest> rows) {
    }

    /** e.g. { "category":"PRIME", "labels":["E","F","G"], "seatsPerRow":16, "aisleAfter":[4,12] } */
    record RowRequest(@NotNull SeatCategory category, @NotEmpty List<String> labels,
                      @Min(1) @Max(40) int seatsPerRow, List<Integer> aisleAfter) {
    }

    record MovieRequest(@NotBlank @Size(max = 150) String title, @Size(max = 2000) String synopsis,
                        @Min(30) @Max(300) int durationMinutes, @NotNull Certificate certificate,
                        @NotNull LocalDate releaseDate, @Size(max = 100) String director, @Size(max = 500) String cast,
                        @NotEmpty Set<String> languages, @NotEmpty Set<String> genres,
                        @Pattern(regexp = "^#[0-9a-fA-F]{6}$") String posterColor,
                        @Size(max = 300) @Pattern(regexp = "^(https://.+)?$", message = "must be an https URL") String posterUrl) {
        MovieSpec toSpec() {
            return new MovieSpec(title, synopsis, durationMinutes, certificate, releaseDate, director, cast,
                    languages, genres, posterColor == null ? "#6d28d9" : posterColor, posterUrl);
        }
    }

    record PosterRequest(@Size(max = 300) @Pattern(regexp = "^(https://.+)?$", message = "must be an https URL") String posterUrl) {
    }

    record ShowRequest(@NotNull Long movieId, @NotNull Long screenId, @NotNull @Future LocalDateTime startTime,
                       @NotBlank String language, @NotNull ShowFormat format,
                       @NotEmpty Map<SeatCategory, BigDecimal> prices) {
    }

    record CancelShowRequest(@NotBlank @Size(max = 200) String reason) {
    }
}
