package ru.mirea.parking.integration;

import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.*;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.*;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.*;
import org.springframework.web.server.ResponseStatusException;

@Component
public class CatalogClient {
    public record Space(UUID id, UUID parkingId, String label, String zone, String type, boolean enabled) {}
    public record Terms(UUID id, UUID parkingId, boolean enabled, BigDecimal tariff) {}

    private final RestClient client;
    private final String token;

    public CatalogClient(@Value("${app.parking-url}") String url, @Value("${app.internal-token}") String token) {
        this.token = token;
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build());
        factory.setReadTimeout(Duration.ofSeconds(3));
        this.client = RestClient.builder().baseUrl(url).requestFactory(factory).build();
    }

    public Terms terms(UUID spaceId) {
        try {
            return request("/internal/spaces/{id}", spaceId).header("X-Internal-Token", token)
                    .retrieve().body(Terms.class);
        } catch (RestClientException ex) {
            throw translate(ex);
        }
    }

    public List<Space> spaces(UUID parkingId, String userToken) {
        try {
            return request("/api/parkings/{id}/spaces", parkingId).headers(h -> h.setBearerAuth(userToken))
                    .retrieve().body(new ParameterizedTypeReference<List<Space>>() {});
        } catch (RestClientException ex) {
            throw translate(ex);
        }
    }

    private RestClient.RequestHeadersSpec<?> request(String path, UUID id) {
        return client.get().uri(path, id).header("X-Correlation-Id", Objects.toString(MDC.get("correlationId"), ""));
    }

    private ResponseStatusException translate(RestClientException ex) {
        if (ex instanceof HttpClientErrorException.NotFound) {
            return new ResponseStatusException(HttpStatus.NOT_FOUND, "Parking or space not found");
        }
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Parking catalog unavailable", ex);
    }
}
