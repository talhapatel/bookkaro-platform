package com.hungrycoders.bookkaro.it;

import com.hungrycoders.bookkaro.common.event.EventPublisher;
import com.hungrycoders.bookkaro.common.event.IntegrationEvent;
import com.hungrycoders.bookkaro.common.security.AuthenticatedUser;
import com.hungrycoders.bookkaro.common.security.JwtTokenService;
import com.hungrycoders.bookkaro.common.security.Role;
import com.jayway.jsonpath.JsonPath;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * Base class for integration tests: the full service against a real Postgres, through MockMvc.
 *
 * <p>Other services are simulated: incoming events via {@link #receive(IntegrationEvent)}, user tokens via
 * {@link #customerToken()}, HTTP dependencies via Fake* beans. Outgoing events are read from the outbox with
 * {@link #publishedEvents(Class)}.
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
@Import({TestcontainersConfig.class, FakeIdentityService.class})
abstract class IntegrationTest {

    private static final AtomicLong USER_IDS = new AtomicLong(System.currentTimeMillis() % 1_000_000 * 1000);

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected JwtTokenService jwt;

    @Autowired
    protected EventPublisher events;

    @Autowired
    protected TransactionTemplate tx;

    @Autowired
    protected JdbcClient db;

    @Autowired
    private ApplicationEventPublisher spring;

    /** A customer JWT as issued by identity-service. */
    protected String customerToken() {
        return token(Role.CUSTOMER);
    }

    protected String adminToken() {
        return token(Role.ADMIN);
    }

    protected String token(Role role) {
        long id = USER_IDS.incrementAndGet();
        return jwt.issue(new AuthenticatedUser(id, "user" + id + "@it.bookkaro.dev", "IT " + role, role)).token();
    }

    protected long userIdOf(String token) {
        return jwt.verify(token).orElseThrow().id();
    }

    /** Delivers an event as if it came from Kafka. */
    protected void receive(IntegrationEvent event) {
        tx.executeWithoutResult(status -> events.publish(event));
    }

    /** Delivers the same event again (at-least-once delivery); the consumer must ignore it. */
    protected void redeliver(IntegrationEvent event) {
        tx.executeWithoutResult(status -> spring.publishEvent(event));
    }

    /** Payloads of events published by this service, oldest first. */
    protected List<String> publishedEvents(Class<? extends IntegrationEvent> type) {
        return db.sql("select payload from platform.outbox_event where event_type = :type order by id")
                .param("type", type.getName()).query(String.class).list();
    }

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

    protected ResultActions putAs(String token, String url, String json) throws Exception {
        var request = put(url).contentType(MediaType.APPLICATION_JSON).content(json);
        if (token != null) request.header("Authorization", "Bearer " + token);
        return mvc.perform(request);
    }

    protected static <T> T read(ResultActions result, String path) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), path);
    }

    protected static long readLong(ResultActions result, String path) throws Exception {
        return ((Number) read(result, path)).longValue();
    }
}
