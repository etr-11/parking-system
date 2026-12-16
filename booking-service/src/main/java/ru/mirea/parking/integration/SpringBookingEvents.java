package ru.mirea.parking.integration;

import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import ru.mirea.parking.domain.BookingEvents;

@Component
class SpringBookingEvents implements BookingEvents {
    private final ApplicationEventPublisher publisher;
    SpringBookingEvents(ApplicationEventPublisher publisher) { this.publisher = publisher; }
    public void publish(BookingCreated event) { publisher.publishEvent(event); }
    public void publish(BookingCancelled event) { publisher.publishEvent(event); }

    @TransactionalEventListener
    void created(BookingCreated event) {
        LoggerFactory.getLogger(getClass()).info("BookingCreated bookingId={}", event.bookingId());
    }

    @TransactionalEventListener
    void cancelled(BookingCancelled event) {
        LoggerFactory.getLogger(getClass()).info("BookingCancelled bookingId={}", event.bookingId());
    }
}
