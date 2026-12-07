package com.hungrycoders.bookkaro.common.security;

import com.hungrycoders.bookkaro.common.error.ErrorCode;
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
 * Stateless JWT security for the whole API.
 * <ul>
 *   <li>/api/v1/admin/** -> ADMIN role</li>
 *   <li>endpoints declared by modules via {@link PublicEndpoints} -> anyone</li>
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
                                    List<PublicEndpoints> modulePublicEndpoints) throws Exception {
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
                    auth.requestMatchers("/actuator/health/**", "/actuator/info", "/error").permitAll();
                    auth.requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll();
                    for (PublicEndpoints module : modulePublicEndpoints) {
                        for (PublicEndpoints.Rule rule : module.rules()) {
                            if (rule.method() == null) auth.requestMatchers(rule.pattern()).permitAll();
                            else auth.requestMatchers(rule.method(), rule.pattern()).permitAll();
                        }
                    }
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
