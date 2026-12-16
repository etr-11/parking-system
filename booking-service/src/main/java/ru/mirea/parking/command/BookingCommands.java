package ru.mirea.parking.command;

import java.time.Instant;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import ru.mirea.parking.domain.*;
import ru.mirea.parking.domain.BookingEvents.*;
import ru.mirea.parking.integration.*;
import ru.mirea.parking.persistence.Bookings;

@Service
public class BookingCommands {
    private final Bookings bookings;
    private final CatalogClient catalog;
    private final SpaceLock lock;
    private final TransactionTemplate transactions;
    private final BookingEvents events;

    public BookingCommands(Bookings bookings, CatalogClient catalog, SpaceLock lock,
                           TransactionTemplate transactions, BookingEvents events) {
        this.bookings = bookings;
        this.catalog = catalog;
        this.lock = lock;
        this.transactions = transactions;
        this.events = events;
    }

    public BookingView create(UUID owner, UUID space, Interval interval) {
        if (!interval.to().isAfter(Instant.now())) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Booking must end in the future");
        var terms = catalog.terms(space);
        if (!terms.enabled()) throw new ResponseStatusException(HttpStatus.CONFLICT, "Space is disabled");
        try {
            return lock.execute(space, () -> transactions.execute(tx -> {
                var booking = new Booking(owner, space, interval.from(), interval.to(), terms.tariff());
                bookings.saveAndFlush(booking);
                events.publish(new BookingCreated(booking.id()));
                return new BookingView(booking);
            }));
        } catch (DataIntegrityViolationException ex) {
            throw conflict(ex);
        }
    }

    public BookingView cancel(UUID owner, UUID id) {
        return change(owner, id, booking -> {
            booking.cancel();
            events.publish(new BookingCancelled(booking.id()));
        });
    }

    public BookingView checkIn(UUID owner, UUID id) {
        return change(owner, id, booking -> booking.checkIn(Instant.now()));
    }

    public BookingView checkOut(UUID owner, UUID id) {
        return change(owner, id, booking -> booking.checkOut(Instant.now()));
    }

    private BookingView change(UUID owner, UUID id, Consumer<Booking> update) {
        try {
            return transactions.execute(tx -> {
                var row = bookings.forUpdate(id, owner)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Booking not found"));
                update.accept(row);
                bookings.flush();
                return new BookingView(row);
            });
        } catch (DataIntegrityViolationException ex) {
            throw conflict(ex);
        }
    }

    private ResponseStatusException conflict(DataIntegrityViolationException ex) {
        Throwable cause = ex.getMostSpecificCause();
        if (cause instanceof org.postgresql.util.PSQLException sql &&
                sql.getServerErrorMessage() != null &&
                ("bookings_no_overlap".equals(sql.getServerErrorMessage().getConstraint())
                 || "bookings_one_checked_in".equals(sql.getServerErrorMessage().getConstraint()))) {
            return new ResponseStatusException(HttpStatus.CONFLICT, "Space is occupied for this operation", ex);
        }
        throw ex;
    }
}
