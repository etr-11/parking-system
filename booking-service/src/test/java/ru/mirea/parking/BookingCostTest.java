package ru.mirea.parking;

import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import ru.mirea.parking.domain.Booking;
import static org.junit.jupiter.api.Assertions.assertEquals;

class BookingCostTest {
    @Test
    void chargesEachStartedHour() {
        var start = Instant.parse("2030-01-01T10:00:00Z");
        var rate = new BigDecimal("100.00");
        assertEquals(new BigDecimal("100.00"), Booking.cost(start, start.plusSeconds(3600), rate));
        assertEquals(new BigDecimal("200.00"), Booking.cost(start, start.plusSeconds(3600).plusNanos(1), rate));
    }
}
