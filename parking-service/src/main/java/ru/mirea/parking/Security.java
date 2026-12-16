package ru.mirea.parking;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.server.resource.authentication.*;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
class Security {
    @Bean
    JwtDecoder jwtDecoder(@Value("${app.jwt-secret}") String secret) {
        return NimbusJwtDecoder.withSecretKey(new SecretKeySpec(
                secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256")).build();
    }

    @Bean
    SecurityFilterChain applicationSecurity(HttpSecurity http, ObjectMapper json) throws Exception {
        var roles = new JwtGrantedAuthoritiesConverter();
        roles.setAuthoritiesClaimName("roles");
        roles.setAuthorityPrefix("ROLE_");
        var converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(roles);
        return http.csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/auth/register", "/api/auth/login", "/parking-docs/**", "/booking-docs/**", "/internal/spaces/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/parkings/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/parkings/**").hasRole("ADMIN")
                        .anyRequest().hasAnyRole("USER", "ADMIN"))
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((req, res, ex) -> error(json, res, 401, "Authentication required"))
                        .accessDeniedHandler((req, res, ex) -> error(json, res, 403, "Access denied")))
                .oauth2ResourceServer(oauth -> oauth.jwt(jwt -> jwt.jwtAuthenticationConverter(converter))
                        .authenticationEntryPoint((req, res, ex) -> error(json, res, 401, "Invalid access token")))
                .build();
    }

    @Bean
    FilterRegistrationBean<Filter> requestContext(ObjectMapper json, @Value("${app.internal-token}") String token) {
        Filter filter = (request, response, chain) -> {
            var req = (HttpServletRequest) request;
            var res = (HttpServletResponse) response;
            String id = req.getHeader("X-Correlation-Id");
            if (id == null || !id.matches("[A-Za-z0-9._-]{1,80}")) id = UUID.randomUUID().toString();
            res.setHeader("X-Correlation-Id", id);
            MDC.put("correlationId", id);
            try {
                String supplied = req.getHeader("X-Internal-Token");
                if (req.getRequestURI().startsWith("/internal/") && (supplied == null ||
                        !MessageDigest.isEqual(token.getBytes(StandardCharsets.UTF_8), supplied.getBytes(StandardCharsets.UTF_8)))) {
                    error(json, res, 403, "Invalid internal token");
                    return;
                }
                chain.doFilter(request, response);
            } finally {
                MDC.remove("correlationId");
            }
        };
        var registration = new FilterRegistrationBean<>(filter);
        registration.setOrder(Integer.MIN_VALUE);
        return registration;
    }

    private static void error(ObjectMapper json, HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        json.writeValue(response.getOutputStream(), Errors.body(status, message));
    }
}
