package com.rayvolt.backend.repository;

import com.rayvolt.backend.model.*;
import com.rayvolt.backend.service.FleetService;
import com.rayvolt.backend.service.MaintenanceTicketService;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.*;
import com.rayvolt.backend.errors.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest
@Tag("PT-32")
abstract class FleetRepositoryContract {
    @Autowired private FleetService service;
    @Autowired private ScooterRepository scooters;
    @Autowired private TripRepository trips;
    @Autowired private ScooterStateRepository states;
    @Autowired private MaintenanceTicketRepository tickets;
    @Autowired private MaintenanceTicketService maintenanceTickets;
    @Autowired private HubRepository hubs;
    @Autowired private JdbcClient jdbc;
    @Autowired private TransactionTemplate transactions;
    private Long hub;

    @BeforeEach
    void prepareHub() {
        jdbc.sql("DELETE FROM trip_bookings").update();
        jdbc.sql("DELETE FROM trips").update();
        jdbc.sql("DELETE FROM maintenance_tickets").update();
        jdbc.sql("DELETE FROM scooter_state_history").update();
        jdbc.sql("DELETE FROM scooter_state").update();
        jdbc.sql("DELETE FROM scooters").update();
        jdbc.sql("DELETE FROM hubs").update();
        hub = 1L;
        jdbc.sql("INSERT INTO hubs (id, name, capacity) VALUES (:id, 'Synthetic hub', 2)").param("id", hub).update();
    }

    @Test
    void capacityBoundariesAndRetirementPersist() {
        Scooter first = service.add("Standard", hub);
        service.add("Patrol", hub);
        assertThatThrownBy(() -> service.add("Standard", hub)).as("Exactly full has no room")
                .isInstanceOf(ConflictException.class);
        service.retire(first.getId());
        assertThat(scooters.findById(first.getId()).orElseThrow().getStatus()).isEqualTo(ScooterStatus.RETIRED);
        assertThat(service.add("Standard", hub)).as("Retirement releases capacity").isNotNull();
        assertThat(jdbc.sql("SELECT count(*) FROM scooters").query(Long.class).single()).isEqualTo(3);
    }

    @Test
    void retirementPreservesPastTripsAndRemovesAnOtherwiseAvailableScooter() {
        var now = java.time.Instant.parse("2026-11-25T10:00:00Z");
        Scooter scooter = service.add("Standard", hub);
        ScooterState state = new ScooterState(new TelemetryReading(scooter.getId(), now, 80, true, 0,
                hub, 40.61, -8.71, PositionStatus.AT_HUB, false), now);
        states.save(state);
        Trip trip = new Trip(scooter.getId(), now.minusSeconds(600), hub, 0, 30, new java.math.BigDecimal("0.50"));
        trip.end(now, state, hub);
        Long tripId = trips.save(trip).getId();
        assertThat(service.findAvailable(hub, null)).extracting(AvailableScooter::id).containsExactly(scooter.getId());

        service.retire(scooter.getId());

        assertThat(service.findAvailable(hub, null)).isEmpty();
        assertThat(trips.findById(tripId)).get().extracting(Trip::getScooterId).isEqualTo(scooter.getId());
        assertThat(trips.findById(tripId)).get().extracting(Trip::getEndedAt).isEqualTo(now);
    }

    @Test
    void unknownHubIsRejectedAndFailedOperationRollsBack() {
        assertThatThrownBy(() -> service.add("Standard", 999L)).isInstanceOf(NotFoundException.class);
        Scooter scooter = new Scooter("Standard", hub);
        assertThatThrownBy(() -> transactions.execute(status -> {
            hubs.findByIdForUpdate(hub);
            scooters.save(scooter);
            throw new IllegalStateException("Synthetic failure");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(scooters.findAll()).as("Failed transaction leaves no scooter behind").isEmpty();
    }

    @Test
    void movesPersistAndReservedScootersCannotRetire() {
        Scooter scooter = service.add("Standard", hub);
        Long destination = 2L;
        jdbc.sql("INSERT INTO hubs (id, name, capacity) VALUES (:id, 'Destination', 1)").param("id", destination).update();
        service.edit(scooter.getId(), "Patrol", destination);
        assertThat(scooters.findById(scooter.getId()).orElseThrow().getHubId()).isEqualTo(destination);
        jdbc.sql("UPDATE scooters SET status = 'RESERVED' WHERE id = :id").param("id", scooter.getId()).update();
        assertThatThrownBy(() -> service.retire(scooter.getId())).isInstanceOf(ConflictException.class);
        assertThat(scooters.findById(scooter.getId()).orElseThrow().getStatus()).isEqualTo(ScooterStatus.RESERVED);
    }

    @Test
    void zeroCapacityAndFullDestinationRejectChanges() {
        Long destination = 2L;
        jdbc.sql("INSERT INTO hubs (id, name, capacity) VALUES (:id, 'Closed hub', 0)").param("id", destination).update();
        assertThatThrownBy(() -> service.add("Standard", destination)).isInstanceOf(ConflictException.class);
        Scooter scooter = service.add("Standard", hub);
        assertThatThrownBy(() -> service.edit(scooter.getId(), "Patrol", destination))
                .isInstanceOf(ConflictException.class);
        assertThat(scooters.findById(scooter.getId()).orElseThrow())
                .usingRecursiveComparison().isEqualTo(scooter);
    }

    @Test
    void listReadsPersistedFleetIncludingRetiredScooters() {
        assertThat(scooters.findAll()).isEmpty();
        Scooter active = service.add("Standard", hub);
        Scooter retired = service.retire(service.add("Patrol", hub).getId());
        assertThat(service.list()).usingRecursiveFieldByFieldElementComparator().containsExactly(active, retired);
        assertThat(service.get(active.getId())).usingRecursiveComparison().isEqualTo(active);
        assertThat(service.get(retired.getId())).usingRecursiveComparison().isEqualTo(retired);
        assertThatThrownBy(() -> service.get(999L)).isInstanceOf(NotFoundException.class);
    }

    @Test
    @Tag("PT-38")
    void ticketAndSlaDeadlinePersist() {
        Scooter scooter = service.add("Standard", hub);

        MaintenanceTicket created = maintenanceTickets.create(scooter.getId(), MaintenanceTicketType.REPAIR,
                "Synthetic brake issue", MaintenanceTicketPriority.HIGH);

        MaintenanceTicket persisted = tickets.findById(created.getId()).orElseThrow();
        assertThat(persisted.getStatus()).isEqualTo(MaintenanceTicketStatus.OPEN);
        assertThat(persisted.getSlaDeadline()).isEqualTo(persisted.getCreatedAt().plusSeconds(4 * 60 * 60));
        assertThat(service.get(scooter.getId()).getStatus()).isEqualTo(ScooterStatus.MAINTENANCE);
    }

    @Test
    @Tag("PT-14")
    void availableScooterSearchFiltersByHubTypeStatusAndBatteryBoundary() {
        jdbc.sql("UPDATE hubs SET capacity = 10 WHERE id = :id").param("id", hub).update();
        Long otherHub = 2L;
        jdbc.sql("INSERT INTO hubs (id, name, capacity) VALUES (:id, 'South Gate', 5)")
                .param("id", otherHub).update();
        Scooter atThreshold = service.add("Standard", hub);
        Scooter belowThreshold = service.add("Standard", hub);
        Scooter otherType = service.add("Cargo", hub);
        Scooter inUse = service.add("Patrol", hub);
        Scooter otherHubScooter = service.add("Standard", otherHub);
        addTelemetry(atThreshold, 10);
        addTelemetry(belowThreshold, 9);
        addTelemetry(otherType, 80);
        addTelemetry(inUse, 80);
        addTelemetry(otherHubScooter, 80);
        jdbc.sql("UPDATE scooters SET status = 'IN_USE' WHERE id = :id")
                .param("id", inUse.getId()).update();

        assertThat(service.findAvailable(hub, "Standard"))
                .extracting(AvailableScooter::id).containsExactly(atThreshold.getId());
        assertThat(service.findAvailable(hub, null))
                .extracting(AvailableScooter::id).containsExactlyInAnyOrder(atThreshold.getId(), otherType.getId());
        assertThat(service.findAvailable(otherHub, null))
                .extracting(AvailableScooter::id).containsExactly(otherHubScooter.getId());
        assertThat(service.findAvailable(null, null))
                .extracting(AvailableScooter::id)
                .containsExactlyInAnyOrder(atThreshold.getId(), otherType.getId(), otherHubScooter.getId());
    }

    @Test
    @Tag("PT-14")
    void scooterWithoutTelemetryIsNotAvailable() {
        Scooter withTelemetry = service.add("Standard", hub);
        service.add("Standard", hub);
        addTelemetry(withTelemetry, 80);

        assertThat(service.findAvailable(hub, null))
                .extracting(AvailableScooter::id).containsExactly(withTelemetry.getId());
    }

    @Test
    @Tag("PT-14")
    void scooterLeftOutsideAHubIsNotAvailableAtItsLastHub() {
        Scooter parked = service.add("Standard", hub);
        Scooter outside = service.add("Standard", hub);
        addTelemetry(parked, 80);
        addTelemetry(outside, 80);
        jdbc.sql("UPDATE scooter_state SET position_status = 'OUTSIDE_HUB', hub_id = NULL WHERE scooter_id = :id")
                .param("id", outside.getId()).update();

        assertThat(service.findAvailable(hub, null))
                .extracting(AvailableScooter::id).containsExactly(parked.getId());
    }

    private void addTelemetry(Scooter scooter, int battery) {
        jdbc.sql("""
                INSERT INTO scooter_state
                    (scooter_id, reading_at, received_at, battery, locked, speed_kmh, hub_id, lat, lon,
                     position_status, fault, odometer_km)
                VALUES (:id, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, :battery, true, 0, :hub, 0, 0,
                        'AT_HUB', false, 0)
                """)
                .param("id", scooter.getId()).param("battery", battery).param("hub", scooter.getHubId()).update();
    }

    @ParameterizedTest
    @CsvSource({"-90, -180", "90, 180", "0, 0"})
    void hubPositionAcceptsBoundaryCoordinates(double lat, double lon) {
        jdbc.sql("UPDATE hubs SET lat = :lat, lon = :lon WHERE id = :id")
                .param("lat", lat).param("lon", lon).param("id", hub).update();
        assertThat(jdbc.sql("SELECT lat FROM hubs WHERE id = :id").param("id", hub)
                .query(Double.class).single()).isEqualTo(lat);
        assertThat(jdbc.sql("SELECT lon FROM hubs WHERE id = :id").param("id", hub)
                .query(Double.class).single()).isEqualTo(lon);
    }

    @ParameterizedTest
    @CsvSource(value = {"-90.01, 0", "90.01, 0", "0, -180.01", "0, 180.01", "NULL, 0", "0, NULL"}, nullValues = "NULL")
    void hubPositionRejectsInvalidOrIncompleteCoordinates(Double lat, Double lon) {
        assertThatThrownBy(() -> jdbc.sql("UPDATE hubs SET lat = :lat, lon = :lon WHERE id = :id")
                .param("lat", lat).param("lon", lon).param("id", hub).update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void unrelatedHubCanBeChangedWhileAnotherHubIsLocked() throws Exception {
        Long otherHub = 2L;
        jdbc.sql("INSERT INTO hubs (id, name, capacity) VALUES (:id, 'Other hub', 1)")
                .param("id", otherHub).update();
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<?> holder = executor.submit(() -> transactions.execute(status -> {
                hubs.findByIdForUpdate(hub);
                locked.countDown();
                awaitRelease(release);
                return null;
            }));
            try {
                assertThat(locked.await(10, TimeUnit.SECONDS)).as("First hub is locked").isTrue();
                Future<Scooter> addition = executor.submit(() -> service.add("Standard", otherHub));
                assertThat(addition.get(5, TimeUnit.SECONDS).getHubId()).isEqualTo(otherHub);
            } finally {
                release.countDown();
            }
            holder.get(10, TimeUnit.SECONDS);
        }
    }

    private static void awaitRelease(CountDownLatch release) {
        try {
            if (!release.await(15, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Lock release timed out");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Lock wait interrupted", exception);
        }
    }

    @Test
    void oppositeMovesDoNotDeadlock() throws Exception {
        Long destination = 2L;
        jdbc.sql("INSERT INTO hubs (id, name, capacity) VALUES (:id, 'Destination', 2)")
                .param("id", destination).update();
        Scooter first = service.add("Standard", hub);
        Scooter second = service.add("Patrol", destination);
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<Scooter> outward = executor.submit(() -> {
                awaitRelease(start);
                return service.edit(first.getId(), first.getType(), destination);
            });
            Future<Scooter> inward = executor.submit(() -> {
                awaitRelease(start);
                return service.edit(second.getId(), second.getType(), hub);
            });
            start.countDown();
            assertThat(outward.get(10, TimeUnit.SECONDS).getHubId()).isEqualTo(destination);
            assertThat(inward.get(10, TimeUnit.SECONDS).getHubId()).isEqualTo(hub);
        }
    }

    @Test
    void concurrentAddsCannotOverfillLastSpace() throws Exception {
        service.add("Standard", hub);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Callable<Boolean> add = () -> {
                ready.countDown();
                if (!start.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Start timed out");
                try { service.add("Standard", hub); return true; }
                catch (ConflictException full) { return false; }
            };
            Future<Boolean> first = executor.submit(add);
            Future<Boolean> second = executor.submit(add);
            assertThat(ready.await(10, TimeUnit.SECONDS)).as("Both callers are ready").isTrue();
            start.countDown();
            assertThat(List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
        }
        assertThat(jdbc.sql("SELECT count(*) FROM scooters").query(Long.class).single()).isEqualTo(2);
    }
}
