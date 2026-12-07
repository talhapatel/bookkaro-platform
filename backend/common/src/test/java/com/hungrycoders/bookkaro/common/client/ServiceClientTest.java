package com.hungrycoders.bookkaro.common.client;

import com.hungrycoders.bookkaro.common.error.BookKaroException;
import com.hungrycoders.bookkaro.common.error.ErrorCode;
import com.sun.net.httpserver.HttpServer;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** A call to another service behaves like a local method call: same exceptions, Optional for 404, fail fast when down. */
class ServiceClientTest {

    record Greeting(String text) {
    }

    private HttpServer server;
    private ServiceClient client;

    @BeforeEach
    void startFakeService() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/ok", exchange -> reply(exchange, 200, "{\"text\":\"hello\"}"));
        server.createContext("/missing", exchange -> reply(exchange, 404,
                "{\"code\":\"NOT_FOUND\",\"detail\":\"Booking 7 not found\"}"));
        server.createContext("/taken", exchange -> reply(exchange, 409,
                "{\"code\":\"SEATS_UNAVAILABLE\",\"detail\":\"Seat A1 was just taken\"}"));
        server.start();
        client = clientFor("http://127.0.0.1:" + server.getAddress().getPort());
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void successNotFoundAndBusinessErrors() {
        assertThat(client.get(Greeting.class, "/ok").text()).isEqualTo("hello");
        assertThat(client.find(Greeting.class, "/missing")).isEmpty();
        assertThatThrownBy(() -> client.get(Greeting.class, "/taken"))
                .isInstanceOfSatisfying(BookKaroException.class, e -> {
                    assertThat(e.code()).isEqualTo(ErrorCode.SEATS_UNAVAILABLE);   // same error code as in the other service
                    assertThat(e.getMessage()).isEqualTo("Seat A1 was just taken");
                });
    }

    @Test
    void aServiceThatIsDownGivesAClearErrorAndOpensTheCircuitBreaker() {
        var down = clientFor("http://127.0.0.1:1");
        for (int i = 0; i < 6; i++) {
            assertThatThrownBy(() -> down.get(Greeting.class, "/ok"))
                    .isInstanceOfSatisfying(BookKaroException.class,
                            e -> assertThat(e.code()).isEqualTo(ErrorCode.DEPENDENCY_UNAVAILABLE));
        }
    }

    private static ServiceClient clientFor(String url) {
        return new ServiceClient("test-service", RestClient.builder().baseUrl(url).build(),
                CircuitBreaker.ofDefaults("test"), JsonMapper.builder().build());
    }

    private static void reply(com.sun.net.httpserver.HttpExchange exchange, int status, String json) throws IOException {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", status == 200 ? "application/json" : "application/problem+json");
        exchange.sendResponseHeaders(status, body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }
}
