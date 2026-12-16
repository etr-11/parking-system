package ru.mirea.parking.catalog;

import jakarta.persistence.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@Entity
@Table(name="parkings")
class Parking {
    @Id UUID id;
    String name;
    String address;
    BigDecimal tariff;
    protected Parking() {}
    Parking(ParkingInput input) {
        id = UUID.randomUUID();
        name = input.name();
        address = input.address();
        tariff = input.tariff();
    }
}

@Entity
@Table(name="spaces")
class Space {
    @Id UUID id;
    UUID parkingId;
    String label;
    String zone;
    String type;
    boolean enabled;
    protected Space() {}
    Space(UUID parkingId, SpaceInput input) {
        id = UUID.randomUUID();
        this.parkingId = parkingId;
        label = input.label();
        zone = input.zone();
        type = input.type();
        enabled = input.enabled();
    }
}

interface Parkings extends JpaRepository<Parking, UUID> {}
interface Spaces extends JpaRepository<Space, UUID> {
    List<Space> findByParkingIdOrderByLabel(UUID parkingId);
}

record ParkingInput(@NotBlank @Size(max=120) String name, @NotBlank @Size(max=240) String address,
                    @NotNull @Positive @Digits(integer=10, fraction=2) BigDecimal tariff) {}
record TariffInput(@NotNull @Positive @Digits(integer=10, fraction=2) BigDecimal tariff) {}
record SpaceInput(@NotBlank @Size(max=40) String label, @NotBlank @Size(max=40) String zone,
                  @NotBlank @Size(max=30) String type, boolean enabled) {}
record ParkingView(UUID id, String name, String address, BigDecimal tariff) {
    ParkingView(Parking row) { this(row.id, row.name, row.address, row.tariff); }
}
record SpaceView(UUID id, UUID parkingId, String label, String zone, String type, boolean enabled) {
    SpaceView(Space row) { this(row.id, row.parkingId, row.label, row.zone, row.type, row.enabled); }
}
record InternalSpace(UUID id, UUID parkingId, boolean enabled, BigDecimal tariff) {}

@Service
class CatalogService {
    private final Parkings parkings;
    private final Spaces spaces;
    CatalogService(Parkings parkings, Spaces spaces) { this.parkings = parkings; this.spaces = spaces; }

    List<ParkingView> list() { return parkings.findAll().stream().map(ParkingView::new).toList(); }
    ParkingView details(UUID id) { return new ParkingView(parking(id)); }
    List<SpaceView> spaces(UUID id) {
        parking(id);
        return spaces.findByParkingIdOrderByLabel(id).stream().map(SpaceView::new).toList();
    }
    ParkingView create(ParkingInput input) { return new ParkingView(parkings.save(new Parking(input))); }
    SpaceView addSpace(UUID id, SpaceInput input) {
        parking(id);
        try {
            return new SpaceView(spaces.saveAndFlush(new Space(id, input)));
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Space label already exists in this parking");
        }
    }
    @Transactional
    ParkingView tariff(UUID id, TariffInput input) {
        Parking row = parking(id);
        row.tariff = input.tariff();
        return new ParkingView(row);
    }
    InternalSpace internal(UUID id) {
        var row = spaces.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Space not found"));
        return new InternalSpace(row.id, row.parkingId, row.enabled, parking(row.parkingId).tariff);
    }
    private Parking parking(UUID id) {
        return parkings.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Parking not found"));
    }
}

@RestController
class CatalogController {
    private final CatalogService catalog;
    CatalogController(CatalogService catalog) { this.catalog = catalog; }

    @GetMapping("/api/parkings")
    List<ParkingView> list() { return catalog.list(); }

    @GetMapping("/api/parkings/{id}")
    ParkingView details(@PathVariable UUID id) { return catalog.details(id); }

    @GetMapping("/api/parkings/{id}/spaces")
    List<SpaceView> spaces(@PathVariable UUID id) { return catalog.spaces(id); }

    @PostMapping("/api/parkings")
    @ResponseStatus(HttpStatus.CREATED)
    ParkingView create(@Valid @RequestBody ParkingInput input) { return catalog.create(input); }

    @PostMapping("/api/parkings/{id}/spaces")
    @ResponseStatus(HttpStatus.CREATED)
    SpaceView addSpace(@PathVariable UUID id, @Valid @RequestBody SpaceInput input) { return catalog.addSpace(id, input); }

    @PutMapping("/api/parkings/{id}/tariff")
    ParkingView tariff(@PathVariable UUID id, @Valid @RequestBody TariffInput input) { return catalog.tariff(id, input); }

    @GetMapping("/internal/spaces/{id}")
    @io.swagger.v3.oas.annotations.Hidden
    InternalSpace internal(@PathVariable UUID id) { return catalog.internal(id); }
}
