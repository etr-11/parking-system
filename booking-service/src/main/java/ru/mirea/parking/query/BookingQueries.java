package ru.mirea.parking.query;

import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import ru.mirea.parking.domain.*;
import ru.mirea.parking.integration.CatalogClient;
import ru.mirea.parking.integration.CatalogClient.Space;
import ru.mirea.parking.persistence.Bookings;

@Service
public class BookingQueries {
    private final CatalogClient catalog;
    private final Bookings bookings;

    public BookingQueries(CatalogClient catalog, Bookings bookings) {
        this.catalog = catalog;
        this.bookings = bookings;
    }

    public List<Space> availability(UUID parking, Interval interval, String token) {
        var spaces = catalog.spaces(parking, token).stream().filter(Space::enabled).toList();
        if (spaces.isEmpty()) return spaces;
        var occupied = bookings.overlapping(spaces.stream().map(Space::id).toList(), interval.from(), interval.to());
        return spaces.stream().filter(space -> !occupied.contains(space.id())).toList();
    }

    public List<BookingView> list(UUID owner) {
        return bookings.findByOwnerIdOrderByStartsAtDesc(owner).stream().map(BookingView::new).toList();
    }

    public BookingView details(UUID owner, UUID id) {
        return bookings.findByIdAndOwnerId(id, owner).map(BookingView::new)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Booking not found"));
    }
}
