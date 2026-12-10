package com.hungrycoders.bookkaro.common.security;

import com.hungrycoders.bookkaro.common.error.ErrorCode;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import java.io.IOException;
import java.util.List;

/**
 * Stateless JWT security - the same rules in every service (it comes from this shared library).
 * <ul>
 *   <li>/api/v1/admin/** -> ADMIN role</li>
 *   <li>/internal/** -> SERVICE role (other BookKaro services only)</li>
 *   <li>endpoints declared by the service via {@link PublicEndpoints} -> anyone</li>
 *   <li>everything else -> any logged-in user</li>
 * </ul>
 * Finer rules ("only the owner can cancel") live in the services, where the business knowledge is.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
class SecurityConfig {

    @Bean
    SecurityFilterChain apiSecurity(HttpSecurity http, JwtTokenService tokens,
                                    List<PublicEndpoints> servicePublicEndpoints) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable) // no cookies -> no CSRF risk
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((req, res, ex) ->
                                writeProblem(res, ErrorCode.UNAUTHORIZED, "Please sign in to continue"))
                        .accessDeniedHandler((req, res, ex) ->
                                writeProblem(res, ErrorCode.FORBIDDEN, "You are not allowed to do this")))
                .authorizeHttpRequests(auth -> {
                    // Server-Sent Events / async responses: Spring re-dispatches the SAME request when the stream ends.
                    // It was already authorised on the way in, so don't check it a second time (there is no JWT filter
                    // run on that internal dispatch).
                    auth.dispatcherTypeMatchers(DispatcherType.ASYNC).permitAll();
                    auth.requestMatchers("/actuator/health/**", "/actuator/info", "/error").permitAll();
                    auth.requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll();
                    for (PublicEndpoints declared : servicePublicEndpoints) {
                        for (PublicEndpoints.Rule rule : declared.rules()) {
                            if (rule.method() == null) auth.requestMatchers(rule.pattern()).permitAll();
                            else auth.requestMatchers(rule.method(), rule.pattern()).permitAll();
                        }
                    }
                    // service-to-service endpoints: never routed by the API gateway, and only SERVICE tokens get in
                    auth.requestMatchers("/internal/**").hasRole(Role.SERVICE.name());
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
