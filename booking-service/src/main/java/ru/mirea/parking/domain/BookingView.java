package ru.mirea.parking.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record BookingView(UUID id, UUID spaceId, Instant from, Instant to, Booking.Status status,
                          BigDecimal tariff, BigDecimal estimatedCost, BigDecimal finalCost,
                          Instant checkedInAt, Instant checkedOutAt) {
    public BookingView(Booking row) {
        this(row.id(), row.spaceId(), row.startsAt(), row.endsAt(), row.status(),
                row.tariff(), row.estimatedCost(), row.finalCost(), row.checkedInAt(), row.checkedOutAt());
    }
}
