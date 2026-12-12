package com.hungrycoders.bookkaro.common.security;

import com.hungrycoders.bookkaro.common.error.ErrorCode;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import java.io.IOException;
import java.util.List;

/**
 * Stateless JWT security shared by all services.
 * <ul>
 *   <li>/api/v1/admin/** requires ADMIN</li>
 *   <li>/internal/** requires SERVICE</li>
 *   <li>{@link PublicEndpoints} declared by the service are open</li>
 *   <li>everything else requires authentication</li>
 * </ul>
 * Resource-level rules (e.g. only the owner may cancel) are enforced in the services.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
class SecurityConfig {

    @Bean
    SecurityFilterChain apiSecurity(HttpSecurity http, JwtTokenService tokens,
                                    List<PublicEndpoints> servicePublicEndpoints) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable) // stateless, no cookies
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((req, res, ex) ->
                                writeProblem(res, ErrorCode.UNAUTHORIZED, "Please sign in to continue"))
                        .accessDeniedHandler((req, res, ex) ->
                                writeProblem(res, ErrorCode.FORBIDDEN, "You are not allowed to do this")))
                .authorizeHttpRequests(auth -> {
                    // Async/SSE responses are re-dispatched without the JWT filter; the request was already authorised.
                    auth.dispatcherTypeMatchers(DispatcherType.ASYNC).permitAll();
                    // The shared demo identity cannot use a public tool endpoint to perform a signed-in write.
                    auth.requestMatchers(request -> {
                        var authentication = SecurityContextHolder.getContext().getAuthentication();
                        return !"GET".equals(request.getMethod()) && authentication != null
                                && authentication.getPrincipal() instanceof AuthenticatedUser user
                                && user.role() == Role.DEMO_ADMIN;
                    }).denyAll();
                    auth.requestMatchers("/actuator/health/**", "/actuator/info", "/error").permitAll();
                    auth.requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll();
                    for (PublicEndpoints declared : servicePublicEndpoints) {
                        for (PublicEndpoints.Rule rule : declared.rules()) {
                            if (rule.method() == null) auth.requestMatchers(rule.pattern()).permitAll();
                            else auth.requestMatchers(rule.method(), rule.pattern()).permitAll();
                        }
                    }
                    // service-to-service endpoints, not routed by the gateway
                    auth.requestMatchers("/internal/**").hasRole(Role.SERVICE.name());
                    auth.requestMatchers(HttpMethod.GET, "/api/v1/admin/catalog/shows", "/api/v1/admin/ai/rag")
                            .hasAnyRole(Role.ADMIN.name(), Role.DEMO_ADMIN.name());
                    auth.requestMatchers("/api/v1/admin/**", "/actuator/**").hasRole(Role.ADMIN.name());
                    auth.anyRequest().authenticated();
                })
                .addFilterBefore(new JwtAuthenticationFilter(tokens), UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    private static void writeProblem(HttpServletResponse res, ErrorCode code, String detail) throws IOException {
        res.setStatus(code.status().value());
        res.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        String traceId = MDC.get("requestId");
        res.getWriter().write("""
                {"title":"%s","status":%d,"detail":"%s","code":"%s","traceId":%s}"""
                .formatted(code.status().getReasonPhrase(), code.status().value(), detail, code.name(),
                        traceId == null ? "null" : "\"" + traceId + "\""));
    }
}
