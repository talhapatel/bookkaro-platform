package com.hungrycoders.bookkaro.common.client;

import com.hungrycoders.bookkaro.common.error.BookKaroException;
import com.hungrycoders.bookkaro.common.error.ErrorCode;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * HTTP client for calls to another BookKaro service.
 * <ul>
 *   <li>base URL is a DNS name resolved by Kubernetes or Docker</li>
 *   <li>authenticates with a short-lived service token ({@link ServiceClients})</li>
 *   <li>timeouts and a circuit breaker</li>
 *   <li>maps the remote error body back to a {@link BookKaroException}</li>
 * </ul>
 */
public class ServiceClient {

    private final String service;
    private final RestClient http;
    private final CircuitBreaker breaker;
    private final ObjectMapper json;

    ServiceClient(String service, RestClient http, CircuitBreaker breaker, ObjectMapper json) {
        this.service = service;
        this.http = http;
        this.breaker = breaker;
        this.json = json;
    }

    public <T> T get(Class<T> type, String uri, Object... vars) {
        return call(() -> http.get().uri(uri, vars).retrieve().body(type));
    }

    public <T> List<T> getList(ParameterizedTypeReference<List<T>> type, String uri, Object... vars) {
        return call(() -> http.get().uri(uri, vars).retrieve().body(type));
    }

    /** Maps 404 to an empty Optional. */
    public <T> Optional<T> find(Class<T> type, String uri, Object... vars) {
        try {
            return Optional.ofNullable(get(type, uri, vars));
        } catch (BookKaroException e) {
            if (e.code() == ErrorCode.NOT_FOUND) return Optional.empty();
            throw e;
        }
    }

    public <T> T post(Class<T> type, Object body, String uri, Object... vars) {
        return call(() -> {
            var request = http.post().uri(uri, vars);
            if (body != null) request.body(body);
            return request.retrieve().body(type);
        });
    }

    private <T> T call(Supplier<T> request) {
        try {
            return breaker.executeSupplier(() -> {
                try {
                    return request.get();
                } catch (RestClientResponseException e) {
                    BookKaroException translated = translate(e);
                    // 4xx is a caller error and must not count towards the circuit breaker
                    if (e.getStatusCode().is4xxClientError()) throw new ClientError(translated);
                    throw translated;
                }
            });
        } catch (ClientError e) {
            throw e.error;
        } catch (CallNotPermittedException | ResourceAccessException e) {
            throw new BookKaroException(ErrorCode.DEPENDENCY_UNAVAILABLE,
                    service + " is not reachable right now, please try again in a moment");
        }
    }

    private BookKaroException translate(RestClientResponseException e) {
        try {
            JsonNode problem = json.readTree(e.getResponseBodyAsString());
            ErrorCode code = ErrorCode.valueOf(problem.path("code").asText());
            return new BookKaroException(code, problem.path("detail").asText(e.getMessage()));
        } catch (RuntimeException notOurErrorFormat) {
            ErrorCode code = e.getStatusCode().value() == HttpStatus.NOT_FOUND.value()
                    ? ErrorCode.NOT_FOUND : ErrorCode.DEPENDENCY_UNAVAILABLE;
            return new BookKaroException(code, service + " answered " + e.getStatusCode());
        }
    }

    /** Lets a 4xx pass through the circuit breaker without being recorded as a failure. */
    private static final class ClientError extends RuntimeException {
        private final BookKaroException error;

        ClientError(BookKaroException error) {
            super(error.getMessage(), null, false, false);
            this.error = error;
        }
    }
}
