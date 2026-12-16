package ru.mirea.parking.domain;

import java.util.UUID;

public interface BookingEvents {
    record BookingCreated(UUID bookingId) {}
    record BookingCancelled(UUID bookingId) {}

    void publish(BookingCreated event);
    void publish(BookingCancelled event);
}
