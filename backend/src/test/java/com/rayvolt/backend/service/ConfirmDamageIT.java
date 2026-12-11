package com.rayvolt.backend.service;

import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.*;
import com.rayvolt.backend.support.TestRiders;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import static com.rayvolt.backend.support.TestTokens.rider;
import static com.rayvolt.backend.support.TestTokens.technician;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:confirm-damage")
@AutoConfigureMockMvc
@Tag("PT-59")
class ConfirmDamageIT {
    private static final long RIDER_ID = 8591L;
    private static final long LATER_RIDER_ID = 8592L;
    private static final long CONTRACTOR_ID = 8593L;
    private static final String TECHNICIAN_EMAIL = "pt59-technician@it.valdren.example";
    @Autowired MockMvc mvc;
    @Autowired JdbcClient jdbc;
    @Autowired TripRiderRepository riders;
    @Autowired ScooterRepository scooters;
    @Autowired ScooterStateRepository states;
    @Autowired TripRepository trips;
    @Autowired MaintenanceTicketRepository tickets;
    @Autowired UserAccountRepository users;
    @Autowired TripRulesService rules;
    @Autowired PaymentGateway payments;
    @Autowired DepositAccountRepository accounts;
    @Autowired DepositHoldRepository holds;
    private final Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
    private Long hubId;
    private Long scooterId;
    private Long tripId;
    private Long ticketId;
    private Long technicianId;

    @BeforeEach
    void riderReportedDamage() throws Exception {
        for (String table : List.of("deposit_holds", "deposit_accounts", "trip_bookings", "maintenance_tickets",
                "trips", "trip_riders", "scooter_state_history", "scooter_state", "scooters")) {
            jdbc.sql("DELETE FROM " + table).update();
        }
        TestRiders.deleteAccounts(jdbc);
        jdbc.sql("DELETE FROM users WHERE email = :email").param("email", TECHNICIAN_EMAIL).update();
        hubId = jdbc.sql("SELECT id FROM hubs WHERE name = 'Main Gate'").query(Long.class).single();
        TestRiders.save(jdbc, riders, new TripRider(RIDER_ID, RiderCategory.WORKER, true, LocalDate.of(2099, 12, 31)));
        TestRiders.save(jdbc, riders, new TripRider(LATER_RIDER_ID, RiderCategory.WORKER, true, LocalDate.of(2099, 12, 31)));
        technicianId = users.save(new UserAccount("PT-59 technician", TECHNICIAN_EMAIL, "no-login",
                Role.TECHNICIAN, null)).getId();
        setDamageFee("40.00");

        tripId = rideAndEnd(RIDER_ID, "{\"reportDamage\": true, \"damageDescription\": \"Front brake does not work\"}");
        MaintenanceTicket ticket = tickets.findAll().getFirst();
        ticket.assignToTechnician(technicianId);
        ticketId = tickets.save(ticket).getId();
    }

    private void setDamageFee(String fee) {
        rules.update(new RuleValues(10, 5, new BigDecimal("0.50"), new BigDecimal("5.00"), new BigDecimal(fee),
                new BigDecimal("2.00"), new BigDecimal("20.00")), "ana");
    }

    private Long rideAndEnd(long riderId, String body) throws Exception {
        return rideAndEnd(riderId, body, null);
    }

    private Long rideAndEnd(long riderId, String body, DepositHold hold) throws Exception {
        if (scooterId == null) {
            scooterId = scooters.save(new Scooter("Standard", hubId)).getId();
        }
        jdbc.sql("UPDATE scooters SET status = 'IN_USE' WHERE id = :id").param("id", scooterId).update();
        Trip trip = new Trip(riderId, scooterId, now.minusSeconds(600), hubId, 0, 30, rules.current());
        trip.confirmUnlock();
        Long id = trips.save(trip).getId();
        if (hold != null) {
            payments.attach(hold, id);
        }
        states.save(new ScooterState(new TelemetryReading(scooterId, now, 80, true, 0, hubId,
                40.6108, -8.7175, PositionStatus.AT_HUB, false), now));
        mvc.perform(post("/api/trips/" + id + "/end").with(rider(String.valueOf(riderId)))
                .contentType("application/json").content(body)).andExpect(status().isOk());
        return id;
    }

    private ResultActions confirm(String fee) throws Exception {
        return mvc.perform(post("/api/maintenance-tickets/" + ticketId + "/damage/confirm")
                .with(technician(String.valueOf(technicianId)))
                .contentType("application/json").content("{\"fee\": " + fee + "}"));
    }

    private ResultActions reject() throws Exception {
        return mvc.perform(post("/api/maintenance-tickets/" + ticketId + "/damage/reject")
                .with(technician(String.valueOf(technicianId))));
    }

    private Long contractorReportedDamage() throws Exception {
        TestRiders.save(jdbc, riders, new TripRider(CONTRACTOR_ID, RiderCategory.CONTRACTOR, true, LocalDate.of(2099, 12, 31)));
        accounts.save(new DepositAccount(CONTRACTOR_ID, new BigDecimal("40.00")));
        Long contractorTrip = rideAndEnd(CONTRACTOR_ID,
                "{\"reportDamage\": true, \"damageDescription\": \"Cracked deck\"}", payments.hold(CONTRACTOR_ID));
        MaintenanceTicket ticket = tickets.findAll().stream()
                .filter(saved -> contractorTrip.equals(saved.getTripId())).findFirst().orElseThrow();
        ticket.assignToTechnician(technicianId);
        ticketId = tickets.save(ticket).getId();
        return contractorTrip;
    }

    private DepositSettlement settlement(Long trip) {
        return trips.findById(trip).orElseThrow().getDepositSettlement();
    }

    private String holdStatus(Long trip) {
        return holds.findAll().stream().filter(hold -> trip.equals(hold.getTripId())).findFirst().orElseThrow().getStatus();
    }

    private BigDecimal damageCharge(Long trip) {
        return trips.findById(trip).orElseThrow().getDamageCharge();
    }

    @Test
    void damageReportTicketKeepsTheTripItWasOpenedFrom() {
        MaintenanceTicket ticket = tickets.findById(ticketId).orElseThrow();
        assertThat(ticket.getTripId()).isEqualTo(tripId);
        assertThat(ticket.getDamageStatus()).isEqualTo(DamageStatus.PENDING);
    }

    @Test
    void confirmedDamageIsChargedOnceToTheRiderWhoReportedItNotToTheLastRider() throws Exception {
        Long laterTrip = rideAndEnd(LATER_RIDER_ID, "{}");

        confirm("25.50").andExpect(status().isOk());
        confirm("25.50").andExpect(status().isConflict());
        reject().andExpect(status().isConflict());

        assertThat(damageCharge(tripId)).isEqualByComparingTo("25.50");
        assertThat(trips.findById(tripId).orElseThrow().getRiderId()).isEqualTo(RIDER_ID);
        assertThat(damageCharge(laterTrip)).isNull();
        assertThat(tickets.findById(ticketId).orElseThrow().getDamageStatus()).isEqualTo(DamageStatus.CONFIRMED);
    }

    @Test
    void rejectedDamageChargesNothing() throws Exception {
        reject().andExpect(status().isOk());

        assertThat(damageCharge(tripId)).isNull();
        assertThat(tickets.findById(ticketId).orElseThrow().getDamageStatus()).isEqualTo(DamageStatus.REJECTED);
    }

    @Test
    void feeAboveTheDamageFeeChangesNothing() throws Exception {
        confirm("40.01").andExpect(status().isBadRequest());

        assertThat(damageCharge(tripId)).isNull();
        assertThat(tickets.findById(ticketId).orElseThrow().getDamageStatus()).isEqualTo(DamageStatus.PENDING);
        confirm("40.00").andExpect(status().isOk());
    }

    @Test
    void feeWithFractionsOfACentKeepsTheTicketPendingAndTheDepositHeld() throws Exception {
        Long contractorTrip = contractorReportedDamage();

        confirm("0.001").andExpect(status().isBadRequest());

        assertThat(damageCharge(contractorTrip)).isNull();
        assertThat(tickets.findById(ticketId).orElseThrow().getDamageStatus()).isEqualTo(DamageStatus.PENDING);
        assertThat(holdStatus(contractorTrip)).isEqualTo("HELD");
        assertThat(settlement(contractorTrip)).isNull();
        confirm("0.01").andExpect(status().isOk());
        assertThat(damageCharge(contractorTrip)).isEqualByComparingTo("0.01");
    }

    @Test
    void limitIsTheDamageFeeOfTheTripNotTheOneSetLater() throws Exception {
        setDamageFee("100.00");

        confirm("50.00").andExpect(status().isBadRequest());
        assertThat(damageCharge(tripId)).isNull();
    }

    @Test
    void operatorTicketCannotCharge() throws Exception {
        MaintenanceTicket operatorTicket = new MaintenanceTicket(null, scooterId, MaintenanceTicketType.REPAIR,
                "Loose bell", MaintenanceTicketPriority.LOW, now);
        operatorTicket.assignToTechnician(technicianId);
        ticketId = tickets.save(operatorTicket).getId();

        confirm("10.00").andExpect(status().isConflict());
        assertThat(damageCharge(tripId)).isNull();
    }

    @Test
    void depositStaysOnHoldUntilTheTechnicianDecides() throws Exception {
        Long contractorTrip = contractorReportedDamage();

        assertThat(holdStatus(contractorTrip)).isEqualTo("HELD");
        assertThat(settlement(contractorTrip)).isNull();
    }

    @Test
    void confirmedDamageIsTakenFromTheDeposit() throws Exception {
        Long contractorTrip = contractorReportedDamage();

        confirm("15.00").andExpect(status().isOk());

        DepositSettlement settled = settlement(contractorTrip);
        assertThat(settled.heldAmount()).isEqualByComparingTo("20.00");
        assertThat(settled.capturedAmount()).isEqualByComparingTo("15.00");
        assertThat(settled.releasedAmount()).isEqualByComparingTo("5.00");
        assertThat(holdStatus(contractorTrip)).isEqualTo("CAPTURED");
    }

    @Test
    void rejectedDamageReturnsTheDeposit() throws Exception {
        Long contractorTrip = contractorReportedDamage();

        reject().andExpect(status().isOk());

        DepositSettlement settled = settlement(contractorTrip);
        assertThat(settled.capturedAmount()).isEqualByComparingTo("0.00");
        assertThat(settled.releasedAmount()).isEqualByComparingTo("20.00");
        assertThat(holdStatus(contractorTrip)).isEqualTo("RELEASED");
    }
}
