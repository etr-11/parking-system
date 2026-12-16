package ru.mirea.parking.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@Entity
@Table(name="bookings")
public class Booking {
    public enum Status { RESERVED, CHECKED_IN, COMPLETED, CANCELLED }

    @Id private UUID id;
    private UUID ownerId;
    private UUID spaceId;
    private Instant startsAt;
    private Instant endsAt;
    @Enumerated(EnumType.STRING) private Status status;
    private BigDecimal tariff;
    private BigDecimal estimatedCost;
    private BigDecimal finalCost;
    private Instant checkedInAt;
    private Instant checkedOutAt;

    protected Booking() {}

    public Booking(UUID ownerId, UUID spaceId, Instant start, Instant end, BigDecimal tariff) {
        this.id = UUID.randomUUID();
        this.ownerId = ownerId;
        this.spaceId = spaceId;
        this.startsAt = start;
        this.endsAt = end;
        this.tariff = tariff;
        this.status = Status.RESERVED;
        this.estimatedCost = cost(start, end, tariff);
    }

    public static BigDecimal cost(Instant start, Instant end, BigDecimal tariff) {
        Duration duration = Duration.between(start, end);
        long seconds = duration.getSeconds();
        long hours = seconds / 3600;
        if (seconds % 3600 != 0 || duration.getNano() != 0) hours++;
        return tariff.multiply(BigDecimal.valueOf(hours));
    }

    public void cancel() {
        require(Status.RESERVED);
        status = Status.CANCELLED;
    }

    public void checkIn(Instant now) {
        require(Status.RESERVED);
        if (now.isBefore(startsAt) || !now.isBefore(endsAt)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Check-in is outside the reservation interval");
        }
        checkedInAt = now;
        status = Status.CHECKED_IN;
    }

    public void checkOut(Instant now) {
        require(Status.CHECKED_IN);
        checkedOutAt = now.isBefore(checkedInAt) ? checkedInAt : now;
        finalCost = cost(checkedInAt, checkedOutAt, tariff);
        status = Status.COMPLETED;
    }

    private void require(Status expected) {
        if (status != expected) throw new ResponseStatusException(HttpStatus.CONFLICT, "Invalid booking state");
    }

    public UUID id() { return id; }
    public UUID ownerId() { return ownerId; }
    public UUID spaceId() { return spaceId; }
    public Instant startsAt() { return startsAt; }
    public Instant endsAt() { return endsAt; }
    public Status status() { return status; }
    public BigDecimal tariff() { return tariff; }
    public BigDecimal estimatedCost() { return estimatedCost; }
    public BigDecimal finalCost() { return finalCost; }
    public Instant checkedInAt() { return checkedInAt; }
    public Instant checkedOutAt() { return checkedOutAt; }
}
