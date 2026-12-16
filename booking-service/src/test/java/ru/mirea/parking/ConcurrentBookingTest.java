package ru.mirea.parking;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.utility.DockerImageName;
import ru.mirea.parking.command.BookingCommands;
import ru.mirea.parking.domain.*;
import ru.mirea.parking.integration.CatalogClient;
import ru.mirea.parking.persistence.Bookings;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@Testcontainers
@SpringBootTest
class ConcurrentBookingTest {
    @Container static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16");
    @Container static final GenericContainer<?> REDIS = new GenericContainer<>(DockerImageName.parse("redis:7-alpine")).withExposedPorts(6379);

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        registry.add("app.jwt-secret", () -> "integration-test-secret-at-least-32-bytes");
        registry.add("app.internal-token", () -> "test-token");
    }

    @Autowired BookingCommands commands;
    @Autowired Bookings bookings;
    @MockitoBean CatalogClient catalog;

    @Test
    void oneParallelCommandWinsAndDatabaseIndependentlyRejectsOverlap() throws Exception {
        UUID space = UUID.randomUUID();
        var tariff = new BigDecimal("120.00");
        when(catalog.terms(space)).thenReturn(new CatalogClient.Terms(space, UUID.randomUUID(), true, tariff));
        Instant start = Instant.now().plusSeconds(120);
        var interval = new Interval(start, start.plusSeconds(3600));
        var ready = new CyclicBarrier(2);
        Callable<Integer> attempt = () -> {
            ready.await(10, TimeUnit.SECONDS);
            try {
                commands.create(UUID.randomUUID(), space, interval);
                return 201;
            } catch (ResponseStatusException ex) {
                return ex.getStatusCode().value();
            }
        };
        var pool = Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(attempt);
            var second = pool.submit(attempt);
            var results = java.util.stream.Stream.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS)).sorted().toList();
            assertEquals(java.util.List.of(201, 409), results);
            assertEquals(1, bookings.count());
            assertThrows(DataIntegrityViolationException.class, () -> bookings.saveAndFlush(
                    new Booking(UUID.randomUUID(), space, interval.from(), interval.to(), tariff)));
            assertDoesNotThrow(() -> bookings.saveAndFlush(
                    new Booking(UUID.randomUUID(), space, interval.to(), interval.to().plusSeconds(3600), tariff)));
        } finally {
            pool.shutdownNow();
        }
    }
}
