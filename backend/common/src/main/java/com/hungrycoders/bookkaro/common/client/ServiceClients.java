package com.hungrycoders.bookkaro.common.client;

import com.hungrycoders.bookkaro.common.security.JwtTokenService;
import com.hungrycoders.bookkaro.common.web.CorrelationIdFilter;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;

/**
 * Factory for {@link ServiceClient}s. A service declares who it talks to in ONE config class, e.g.
 * <pre>
 * &#64;Bean BookingClient bookingClient(ServiceClients clients, &#64;Value("${bookkaro.services.booking-url}") String url) {
 *     return new BookingClient(clients.create("booking-service", url));
 * }
 * </pre>
 * The injected {@link RestClient.Builder} is Spring Boot's: it already adds tracing headers, so one trace in
 * Grafana shows the whole chain gateway -> assistant -> booking -> database.
 */
@Component
public class ServiceClients {

    private final RestClient.Builder builder;
    private final CircuitBreakerRegistry breakers;
    private final JwtTokenService tokens;
    private final ObjectMapper json;
    private final String me;

    ServiceClients(RestClient.Builder builder, CircuitBreakerRegistry breakers, JwtTokenService tokens,
                   ObjectMapper json, @Value("${spring.application.name}") String me) {
        this.builder = builder;
        this.breakers = breakers;
        this.tokens = tokens;
        this.json = json;
        this.me = me;
    }

    public ServiceClient create(String service, String baseUrl) {
        var settings = HttpClientSettings.defaults()
                .withConnectTimeout(Duration.ofSeconds(2))   // the service is down -> know it in 2 s
                .withReadTimeout(Duration.ofSeconds(10));    // the service hangs -> give up after 10 s
        RestClient http = builder.clone()
                .baseUrl(baseUrl)
                .requestFactory(ClientHttpRequestFactoryBuilder.jdk().build(settings))
                .requestInterceptor((request, body, next) -> {
                    request.getHeaders().setBearerAuth(tokens.serviceToken(me));
                    String requestId = MDC.get("requestId");
                    if (requestId != null) request.getHeaders().set(CorrelationIdFilter.HEADER, requestId);
                    return next.execute(request, body);
                })
                .build();
        return new ServiceClient(service, http, breakers.circuitBreaker("service:" + service), json);
    }
}
