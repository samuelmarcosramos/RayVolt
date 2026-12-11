package com.rayvolt.backend.service;

import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.*;
import com.rayvolt.backend.support.TestRiders;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import static com.rayvolt.backend.support.TestTokens.rider;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:report-damage")
@AutoConfigureMockMvc
@Tag("PT-37")
class ReportDamageRollbackIT {
    private static final long RIDER_ID = 8371L;
    private static final String DAMAGE = "{\"reportDamage\": true, \"damageDescription\": \"Front brake does not work\"}";
    @Autowired MockMvc mvc;
    @Autowired JdbcClient jdbc;
    @Autowired TripRiderRepository riders;
    @Autowired ScooterRepository scooters;
    @Autowired ScooterStateRepository states;
    @Autowired TripRepository trips;
    @Autowired MaintenanceTicketRepository tickets;
    private final Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
    private Long scooterId;
    private Long tripId;
    private Long hubId;

    @BeforeEach
    void activeTrip() {
        for (String table : List.of("deposit_holds", "deposit_accounts", "trip_bookings", "trips", "trip_riders",
                "maintenance_tickets", "scooter_state_history", "scooter_state", "scooters")) {
            jdbc.sql("DELETE FROM " + table).update();
        }
        TestRiders.deleteAccounts(jdbc);
        hubId = jdbc.sql("SELECT id FROM hubs WHERE name = 'Main Gate'").query(Long.class).single();
        TestRiders.save(jdbc, riders, new TripRider(RIDER_ID, RiderCategory.WORKER, true, LocalDate.of(2099, 12, 31)));
        Scooter scooter = scooters.save(new Scooter("Standard", hubId));
        scooter.changeStatus(ScooterStatus.IN_USE);
        scooterId = scooters.save(scooter).getId();
        Trip trip = new Trip(RIDER_ID, scooterId, now.minusSeconds(600), hubId, 0,
                30, new BigDecimal("0.50"));
        trip.confirmUnlock();
        tripId = trips.save(trip).getId();
    }

    private void telemetry(PositionStatus position, Long hub) {
        states.save(new ScooterState(new TelemetryReading(scooterId, now, 80, position != PositionStatus.MOVING, 0, hub,
                40.6108, -8.7175, position, false), now));
    }

    private ResultActions endWithDamage(long riderId) throws Exception {
        return mvc.perform(post("/api/trips/" + tripId + "/end").with(rider(String.valueOf(riderId)))
                .contentType("application/json").content(DAMAGE));
    }

    private void nothingSaved() {
        assertThat(tickets.findAll()).as("repair ticket rolled back with the failed end").isEmpty();
        assertThat(trips.findById(tripId).orElseThrow().getEndedAt()).isNull();
        assertThat(scooters.findById(scooterId).orElseThrow().getStatus()).isEqualTo(ScooterStatus.IN_USE);
    }

    @Test
    void movingScooterRejectsTheEndAndRollsBackTheTicket() throws Exception {
        telemetry(PositionStatus.MOVING, null);
        endWithDamage(RIDER_ID).andExpect(status().isConflict());
        nothingSaved();
    }

    @Test
    void missingTelemetryRejectsTheEndAndRollsBackTheTicket() throws Exception {
        endWithDamage(RIDER_ID).andExpect(status().isConflict());
        nothingSaved();
    }

    @Test
    void anotherRiderCannotOpenATicket() throws Exception {
        telemetry(PositionStatus.AT_HUB, hubId);
        TestRiders.save(jdbc, riders, new TripRider(RIDER_ID + 1, RiderCategory.WORKER, true, LocalDate.of(2099, 12, 31)));
        endWithDamage(RIDER_ID + 1).andExpect(status().isForbidden());
        nothingSaved();
    }

    @Test
    void secondDamageReportOnAnEndedTripIsRejectedWithoutASecondTicket() throws Exception {
        telemetry(PositionStatus.AT_HUB, hubId);
        endWithDamage(RIDER_ID).andExpect(status().isOk());
        endWithDamage(RIDER_ID).andExpect(status().isConflict());
        assertThat(tickets.findAll()).singleElement().satisfies(ticket -> {
            assertThat(ticket.getScooterId()).isEqualTo(scooterId);
            assertThat(ticket.getPriority()).isEqualTo(MaintenanceTicketPriority.MEDIUM);
            assertThat(ticket.getSlaDeadline()).isEqualTo(ticket.getCreatedAt().plus(24, ChronoUnit.HOURS));
        });
        assertThat(scooters.findById(scooterId).orElseThrow().getStatus()).isEqualTo(ScooterStatus.MAINTENANCE);
    }
}
