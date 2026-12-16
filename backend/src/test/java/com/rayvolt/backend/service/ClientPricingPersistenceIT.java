package com.rayvolt.backend.service;

import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.*;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.*;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.postgresql.PostgreSQLContainer;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest
@Transactional
@Tag("PT-101")
class ClientPricingPersistenceIT {
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18");
    static { POSTGRES.start(); }
    private static final Instant NOW = Instant.parse("2026-12-08T12:00:00Z");
    @DynamicPropertySource static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }
    @TestBean Clock clock;
    static Clock clock() { return Clock.fixed(NOW, ZoneOffset.UTC); }
    @Autowired ClientPricingService pricing;
    @Autowired TripService endings;
    @Autowired TripRepository trips;
    @Autowired ScooterRepository scooters;
    @Autowired ScooterStateRepository states;
    @Autowired HubRepository hubs;
    @Autowired EntityManager entityManager;

    @Test void defaultIsSeededAsTenCents() {
        assertThat(pricing.current().getPricePerKm()).isEqualByComparingTo("0.10");
        assertThat(pricing.current().getChangedBy()).isEqualTo("system");
    }

    @Test void priceAtEndAppliesEvenIfTheTripStartedBeforeTheChangeAndEarlierTripsKeepTheirPrice() {
        Long oldId = activeTrip();
        Long runningId = activeTrip();
        endings.end(oldId);
        pricing.update(new BigDecimal("0.20"), "synthetic-admin");
        endings.end(runningId);
        pricing.update(new BigDecimal("0.30"), "synthetic-admin");
        entityManager.flush();
        entityManager.clear();
        var old = trips.findById(oldId).orElseThrow();
        var recent = trips.findById(runningId).orElseThrow();
        assertThat(old.getClientPricePerKm()).as("Finished trips retain the price saved before the update").isEqualByComparingTo("0.10");
        assertThat(recent.getClientPricePerKm()).as("An already running trip uses the price in force at its end").isEqualByComparingTo("0.20");
        assertThat(recent.getKmRidden()).isEqualTo(2.5);
        assertThat(recent.getTotalCharge()).as("Client billing does not add a per-km rider penalty").isEqualByComparingTo("0");
        assertThat(pricing.current().getPricePerKm()).isEqualByComparingTo("0.30");
    }
    @Test void activeAndCancelledTripsHaveNoAppliedPrice() {
        Long activeId = activeTrip();
        Long cancelledId = activeTrip();
        trips.findById(cancelledId).orElseThrow().cancel(NOW, "Synthetic test cancellation");
        entityManager.flush();
        entityManager.clear();
        assertThat(trips.findById(activeId).orElseThrow().getClientPricePerKm()).isNull();
        assertThat(trips.findById(cancelledId).orElseThrow().getClientPricePerKm()).isNull();
    }
    private Long activeTrip() {
        Long hub = hubs.findAll().getFirst().getId();
        var scooter = scooters.save(new Scooter("Standard", hub));
        scooter.changeStatus(ScooterStatus.IN_USE);
        Long id = scooter.getId();
        var state = new ScooterState(new TelemetryReading(id, NOW, 80, true, 0, hub, 40, -8,
                PositionStatus.AT_HUB, false), NOW);
        org.springframework.test.util.ReflectionTestUtils.setField(state, "odometerKm", 12.5);
        states.save(state);
        return trips.save(new Trip(id, NOW.minusSeconds(600), hub, 10, 30, new BigDecimal("0.50"))).getId();
    }
}
