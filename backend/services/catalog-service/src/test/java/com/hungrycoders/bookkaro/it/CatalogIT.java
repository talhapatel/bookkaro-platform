package com.hungrycoders.bookkaro.it;

import com.hungrycoders.bookkaro.contracts.catalog.ShowCancelled;
import com.hungrycoders.bookkaro.contracts.catalog.ShowScheduled;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** catalog-service: the admin builds a cinema and schedules a show; customers browse; other services get events. */
class CatalogIT extends IntegrationTest {

    @Test
    void adminBuildsACinemaAndSchedulesAShowWhichIsAnnouncedToOtherServices() throws Exception {
        String admin = adminToken();
        long n = System.nanoTime() % 1_000_000;
        long cityId = readLong(postAs(admin, "/api/v1/admin/catalog/cities",
                "{\"name\":\"City %d\",\"state\":\"Test\"}".formatted(n)).andExpect(status().isCreated()), "$.id");
        long venueId = readLong(postAs(admin, "/api/v1/admin/catalog/venues",
                "{\"cityId\":%d,\"name\":\"Cinema %d\",\"address\":\"1 Road\",\"amenities\":[]}".formatted(cityId, n)), "$.id");
        long screenId = readLong(postAs(admin, "/api/v1/admin/catalog/venues/" + venueId + "/screens", """
                {"name":"Audi 1","screenType":"STANDARD","rows":[
                  {"category":"CLASSIC","labels":["A"],"seatsPerRow":4,"aisleAfter":[]}]}"""), "$.id");
        long movieId = readLong(postAs(admin, "/api/v1/admin/catalog/movies", movieJson("Movie " + n, "https://image.tmdb.org/t/p/w500/a.jpg"))
                .andExpect(status().isCreated()), "$.id");
        String start = LocalDate.now().plusDays(2) + "T18:00:00";
        long showId = readLong(postAs(admin, "/api/v1/admin/catalog/shows", """
                {"movieId":%d,"screenId":%d,"startTime":"%s","language":"Hindi","format":"TWO_D","prices":{"CLASSIC":200}}"""
                .formatted(movieId, screenId, start)).andExpect(status().isCreated()), "$.showId");

        // booking-service builds its seat inventory from this event (4 seats)
        assertThat(publishedEvents(ShowScheduled.class)).anyMatch(json -> json.contains("\"showId\":" + showId));

        // overlapping show on the same screen -> 409
        postAs(admin, "/api/v1/admin/catalog/shows", """
                {"movieId":%d,"screenId":%d,"startTime":"%s","language":"Hindi","format":"TWO_D","prices":{"CLASSIC":200}}"""
                .formatted(movieId, screenId, start)).andExpect(status().isConflict());

        // customers browse without logging in
        getAs(null, "/api/v1/cities").andExpect(status().isOk());
        getAs(null, "/api/v1/movies/" + movieId).andExpect(jsonPath("$.posterUrl").value("https://image.tmdb.org/t/p/w500/a.jpg"));
        getAs(null, "/api/v1/shows/" + showId).andExpect(jsonPath("$.movieTitle").value("Movie " + n));

        // the assistant asks through the internal API
        getAs(jwt.serviceToken("assistant-service"), "/internal/v1/catalog/shows/" + showId)
                .andExpect(jsonPath("$.venueName").value("Cinema " + n));

        postAs(admin, "/api/v1/admin/catalog/shows/" + showId + "/cancel", "{\"reason\":\"Projector failure\"}")
                .andExpect(status().isOk());
        assertThat(publishedEvents(ShowCancelled.class)).anyMatch(json -> json.contains("\"showId\":" + showId));
    }

    @Test
    void posterLinksMustBeHttpsAndOnlyAdminsEdit() throws Exception {
        String admin = adminToken();
        String body = movieJson("Poster " + System.nanoTime() % 100000, "https://image.tmdb.org/t/p/w500/abc.jpg");
        long id = readLong(postAs(admin, "/api/v1/admin/catalog/movies", body).andExpect(status().isCreated()), "$.id");
        putAs(admin, "/api/v1/admin/catalog/movies/" + id, body.replace("https://image", "http://image"))
                .andExpect(status().isBadRequest());
        getAs(customerToken(), "/api/v1/admin/catalog/movies").andExpect(status().isForbidden());
        getAs(admin, "/api/v1/admin/catalog/movies").andExpect(status().isOk());
    }

    private static String movieJson(String title, String posterUrl) {
        return """
                {"title":"%s","synopsis":"s","durationMinutes":120,"certificate":"UA","releaseDate":"2024-01-01",
                 "languages":["Hindi"],"genres":["Drama"],"posterColor":"#123456","posterUrl":"%s"}""".formatted(title, posterUrl);
    }
}
