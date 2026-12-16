package ru.mirea.parking.persistence;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import ru.mirea.parking.domain.Booking;

public interface Bookings extends JpaRepository<Booking, UUID> {
    List<Booking> findByOwnerIdOrderByStartsAtDesc(UUID owner);
    Optional<Booking> findByIdAndOwnerId(UUID id, UUID owner);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Booking b where b.id = :id and b.ownerId = :owner")
    Optional<Booking> forUpdate(@Param("id") UUID id, @Param("owner") UUID owner);

    @Query(value = """
            SELECT DISTINCT space_id FROM bookings
            WHERE space_id IN (:spaces) AND status IN ('RESERVED','CHECKED_IN')
              AND tstzrange(starts_at, ends_at, '[)') && tstzrange(:start, :end, '[)')
            """, nativeQuery = true)
    Set<UUID> overlapping(@Param("spaces") Collection<UUID> spaces,
                          @Param("start") Instant start, @Param("end") Instant end);
}
