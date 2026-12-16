package ru.mirea.parking.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import ru.mirea.parking.command.BookingCommands;
import ru.mirea.parking.domain.*;
import ru.mirea.parking.integration.CatalogClient.Space;
import ru.mirea.parking.query.BookingQueries;

@RestController
class BookingController {
    record Create(@NotNull UUID spaceId, @NotNull Instant from, @NotNull Instant to) {}
    private final BookingCommands commands;
    private final BookingQueries queries;

    BookingController(BookingCommands commands, BookingQueries queries) {
        this.commands = commands;
        this.queries = queries;
    }

    @GetMapping("/api/parkings/{id}/availability")
    List<Space> availability(@PathVariable UUID id, @RequestParam Instant from, @RequestParam Instant to,
                             @AuthenticationPrincipal Jwt jwt) {
        return queries.availability(id, new Interval(from, to), jwt.getTokenValue());
    }

    @PostMapping("/api/bookings")
    @ResponseStatus(HttpStatus.CREATED)
    BookingView create(@Valid @RequestBody Create input, @AuthenticationPrincipal Jwt jwt) {
        return commands.create(owner(jwt), input.spaceId(), new Interval(input.from(), input.to()));
    }

    @GetMapping("/api/bookings")
    List<BookingView> list(@AuthenticationPrincipal Jwt jwt) { return queries.list(owner(jwt)); }

    @GetMapping("/api/bookings/{id}")
    BookingView details(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) { return queries.details(owner(jwt), id); }

    @PostMapping("/api/bookings/{id}/cancel")
    BookingView cancel(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) { return commands.cancel(owner(jwt), id); }

    @PostMapping("/api/bookings/{id}/check-in")
    BookingView checkIn(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) { return commands.checkIn(owner(jwt), id); }

    @PostMapping("/api/bookings/{id}/check-out")
    BookingView checkOut(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) { return commands.checkOut(owner(jwt), id); }

    private UUID owner(Jwt jwt) { return UUID.fromString(jwt.getSubject()); }
}
