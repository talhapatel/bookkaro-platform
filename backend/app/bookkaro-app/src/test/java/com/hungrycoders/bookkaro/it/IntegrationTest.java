package com.hungrycoders.bookkaro.it;

import com.jayway.jsonpath.JsonPath;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Base class for integration tests: the WHOLE application (all modules, security, Flyway, outbox relay)
 * against a real Postgres, called through the real HTTP layer with MockMvc.
 *
 * <p>Every test creates its own data with {@link TestFixtures} (unique names), so tests never depend
 * on each other and can share one database and one Spring context (fast).
 */
@SpringBootTest(properties = {
        "bookkaro.demo.enabled=false",
        "bookkaro.events.transport=in-process",
        "bookkaro.events.relay-interval-ms=100",
        "bookkaro.cache.type=simple",
        "bookkaro.booking.expiry-check-ms=3600000",
        "spring.ai.model.chat=none",
        "spring.ai.model.embedding=none"
})
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, TestFixtures.class})
abstract class IntegrationTest {

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected TestFixtures fixtures;

    protected ResultActions getAs(String token, String url) throws Exception {
        var request = get(url);
        if (token != null) request.header("Authorization", "Bearer " + token);
        return mvc.perform(request);
    }

    protected ResultActions postAs(String token, String url, String json, String... headers) throws Exception {
        var request = post(url).contentType(MediaType.APPLICATION_JSON).content(json == null ? "" : json);
        if (token != null) request.header("Authorization", "Bearer " + token);
        for (int i = 0; i + 1 < headers.length; i += 2) request.header(headers[i], headers[i + 1]);
        return mvc.perform(request);
    }

    protected static <T> T read(ResultActions result, String path) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), path);
    }

    protected static long readLong(ResultActions result, String path) throws Exception {
        return ((Number) read(result, path)).longValue();
    }
}
