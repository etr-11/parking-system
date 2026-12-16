package ru.mirea.parking;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.route.*;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.context.annotation.*;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.context.NoOpServerSecurityContextRepository;
import org.springframework.web.server.WebFilter;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@Configuration
@RestController
class Gateway {
    @GetMapping(value="/docs", produces="text/html")
    String docs() {
        return """
                <!doctype html><html lang="en"><meta charset="utf-8"><title>Parking API</title>
                <link rel="stylesheet" href="/webjars/swagger-ui/5.20.1/swagger-ui.css">
                <div id="swagger-ui"></div>
                <script src="/webjars/swagger-ui/5.20.1/swagger-ui-bundle.js"></script>
                <script>SwaggerUIBundle({dom_id:'#swagger-ui',urls:[
                  {url:'/parking-docs',name:'Parking and identity'},
                  {url:'/booking-docs',name:'Booking'}]});</script></html>
                """;
    }

    @Bean
    RouteLocator routes(RouteLocatorBuilder builder,
                        @Value("${PARKING_URL:http://parking-service:8082}") String parkingUrl,
                        @Value("${BOOKING_URL:http://booking-service:8083}") String bookingUrl) {
        return builder.routes()
                .route("booking", route -> route.path("/api/bookings", "/api/bookings/**", "/api/parkings/*/availability", "/booking-docs").uri(bookingUrl))
                .route("parking", route -> route.path("/api/auth/**", "/api/parkings", "/api/parkings/**", "/parking-docs").uri(parkingUrl))
                .build();
    }

    @Bean
    @Order(-200)
    WebFilter correlation() {
        return (exchange, chain) -> {
            String input = exchange.getRequest().getHeaders().getFirst("X-Correlation-Id");
            String id = input != null && input.matches("[A-Za-z0-9._-]{1,80}") ? input : UUID.randomUUID().toString();
            exchange.getResponse().beforeCommit(() -> {
                exchange.getResponse().getHeaders().set("X-Correlation-Id", id);
                return reactor.core.publisher.Mono.empty();
            });
            return chain.filter(exchange.mutate().request(exchange.getRequest().mutate()
                    .headers(headers -> headers.set("X-Correlation-Id", id)).build()).build())
                    .doFinally(signal -> org.slf4j.LoggerFactory.getLogger(Gateway.class).debug(
                            "correlationId={} method={} path={} status={}", id, exchange.getRequest().getMethod(),
                            exchange.getRequest().getPath(), exchange.getResponse().getStatusCode()));
        };
    }

    @Bean
    SecurityWebFilterChain security(ServerHttpSecurity http, @Value("${app.jwt-secret}") String secret) {
        var decoder = NimbusReactiveJwtDecoder.withSecretKey(new SecretKeySpec(
                secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256")).build();
        var entryPoint = (org.springframework.security.web.server.ServerAuthenticationEntryPoint) (exchange, error) -> {
            var response = exchange.getResponse();
            response.setStatusCode(org.springframework.http.HttpStatus.UNAUTHORIZED);
            response.getHeaders().setContentType(org.springframework.http.MediaType.APPLICATION_JSON);
            String body = """
                    {"status":401,"code":"UNAUTHORIZED","message":"Authentication required","correlationId":"%s"}
                    """.formatted(exchange.getRequest().getHeaders().getFirst("X-Correlation-Id"));
            return response.writeWith(reactor.core.publisher.Mono.just(response.bufferFactory().wrap(body.getBytes(StandardCharsets.UTF_8))));
        };
        return http.csrf(ServerHttpSecurity.CsrfSpec::disable)
                .securityContextRepository(NoOpServerSecurityContextRepository.getInstance())
                .authorizeExchange(auth -> auth.pathMatchers("/api/auth/register", "/api/auth/login",
                        "/", "/index.html", "/docs", "/webjars/swagger-ui/**", "/parking-docs", "/booking-docs").permitAll()
                        .anyExchange().authenticated())
                .exceptionHandling(errors -> errors.authenticationEntryPoint(entryPoint))
                .oauth2ResourceServer(oauth -> oauth.authenticationEntryPoint(entryPoint).jwt(jwt -> jwt.jwtDecoder(decoder)))
                .build();
    }
}
