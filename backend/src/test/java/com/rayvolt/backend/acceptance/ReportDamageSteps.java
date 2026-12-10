package com.rayvolt.backend.acceptance;

import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.*;
import com.rayvolt.backend.service.CommandService;
import com.rayvolt.backend.service.DepositService;
import com.rayvolt.backend.support.TestRiders;
import io.cucumber.java.After;
import io.cucumber.java.Before;
import io.cucumber.java.en.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import static com.rayvolt.backend.acceptance.LifecycleSpringConfiguration.NOW;
import static com.rayvolt.backend.support.TestTokens.rider;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

public class ReportDamageSteps {
    private static final long RIDER_ID = 8301L;

    @Autowired JdbcClient jdbc;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired CommandService commands;
    @Autowired DepositService deposits;
    @Autowired TripRepository trips;
    @Autowired TripRiderRepository riders;
    @Autowired ScooterRepository scooters;
    @Autowired ScooterStateRepository states;
    @Autowired MaintenanceTicketRepository tickets;
    @Autowired DepositAccountRepository accounts;
    @Autowired DepositHoldRepository holds;
    private Long scooterId;
    private Long tripId;
    private ResultActions response;

    @Before("@PT-37")
    @After("@PT-37")
    public void cleanData() {
        RideTestData.clear(jdbc, commands);
        jdbc.sql("DELETE FROM maintenance_tickets").update();
        jdbc.sql("DELETE FROM scooter_state_history").update();
        jdbc.sql("DELETE FROM scooter_state").update();
        jdbc.sql("DELETE FROM scooters").update();
    }

    @Given("a rider with an active trip on scooter {int} parked at a hub")
    public void riderWithActiveTrip(int scooter) {
        activeTrip(RiderCategory.WORKER);
    }

    @Given("a contractor with an active trip on scooter {int} and a {int} EUR deposit on hold")
    public void contractorWithDeposit(int scooter, int amount) {
        activeTrip(RiderCategory.CONTRACTOR);
        accounts.save(new DepositAccount(RIDER_ID, new BigDecimal("40.00")));
        DepositHold hold = deposits.hold(RIDER_ID);
        deposits.attach(hold, tripId);
        assertThat(hold.getAmount()).isEqualByComparingTo(BigDecimal.valueOf(amount));
    }

    private void activeTrip(RiderCategory category) {
        Long startHub = hubId("Main Gate");
        Long endHub = hubId("Production Hall");
        TestRiders.save(jdbc, riders, new TripRider(RIDER_ID, category, true, LocalDate.of(2026, 12, 31)));
        Scooter scooter = scooters.save(new Scooter("Standard", startHub));
        scooter.changeStatus(ScooterStatus.IN_USE);
        scooterId = scooters.save(scooter).getId();
        Trip trip = new Trip(RIDER_ID, scooterId, NOW.minusSeconds(600), startHub, 0,
                30, new BigDecimal("0.50"));
        trip.confirmUnlock();
        tripId = trips.save(trip).getId();
        states.save(new ScooterState(new TelemetryReading(scooterId, NOW, 80, true, 0, endHub,
                40.6060, -8.7185, PositionStatus.AT_HUB, false), NOW));
    }

    private Long hubId(String name) {
        return jdbc.sql("SELECT id FROM hubs WHERE name = :name").param("name", name).query(Long.class).single();
    }

    @When("the rider ends the trip reporting damage {string}")
    public void endReportingDamage(String description) throws Exception {
        response = mvc.perform(post("/api/trips/" + tripId + "/end").with(rider(String.valueOf(RIDER_ID)))
                .contentType("application/json")
                .content(json.writeValueAsString(Map.of("reportDamage", true, "damageDescription", description))));
    }

    @When("the rider ends the trip reporting damage with a description of {int} characters")
    public void endWithDescriptionLength(int length) throws Exception {
        endReportingDamage("x".repeat(length));
    }

    @Then("the trip end is {word}")
    public void tripEndResult(String result) throws Exception {
        if (result.equals("accepted")) {
            tripEnded();
        } else {
            tripEndRejected();
        }
    }

    private void tripEndRejected() throws Exception {
        response.andExpect(status().isBadRequest());
        tripStillActive();
    }

    @Then("the trip is saved as ended")
    public void tripEnded() throws Exception {
        response.andExpect(status().isOk());
        assertThat(trips.findById(tripId).orElseThrow().getEndedAt()).isEqualTo(NOW);
    }

    @Then("the trip is still active")
    public void tripStillActive() {
        assertThat(trips.findById(tripId).orElseThrow().getEndedAt()).isNull();
        assertThat(scooters.findById(scooterId).orElseThrow().getStatus()).isEqualTo(ScooterStatus.IN_USE);
    }

    @Then("a damage report for scooter {int} is saved with the description {string}")
    public void damageReportSaved(int scooter, String description) {
        assertThat(ticketsForScooter()).singleElement()
                .satisfies(ticket -> assertThat(ticket.getDescription()).isEqualTo(description));
    }

    @Then("a repair ticket is opened for scooter {int} with the description {string}")
    public void repairTicketOpened(int scooter, String description) {
        assertThat(ticketsForScooter()).singleElement().satisfies(ticket -> {
            assertThat(ticket.getType()).isEqualTo(MaintenanceTicketType.REPAIR);
            assertThat(ticket.getStatus()).isEqualTo(MaintenanceTicketStatus.OPEN);
            assertThat(ticket.getDescription()).isEqualTo(description);
        });
    }

    @Then("no repair ticket is opened for scooter {int}")
    public void noRepairTicket(int scooter) {
        assertThat(ticketsForScooter()).isEmpty();
    }

    @Then("scooter {int} is in maintenance")
    public void scooterInMaintenance(int scooter) {
        assertThat(scooters.findById(scooterId).orElseThrow().getStatus()).isEqualTo(ScooterStatus.MAINTENANCE);
    }

    @Then("the trip has no damage charge")
    public void noDamageCharge() throws Exception {
        response.andExpect(status().isOk());
        Trip trip = trips.findById(tripId).orElseThrow();
        assertThat(trip.getOvertimeCharge().add(trip.getNoHubCharge())).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(hold().getCapturedAmount()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Then("the {int} EUR deposit is still on hold")
    public void depositStillHeld(int amount) {
        DepositHold hold = hold();
        assertThat(hold.getStatus()).isEqualTo("HELD");
        assertThat(hold.getAmount()).isEqualByComparingTo(BigDecimal.valueOf(amount));
        assertThat(accounts.findById(RIDER_ID).orElseThrow().getAvailableBalance())
                .isEqualByComparingTo(new BigDecimal("40.00").subtract(BigDecimal.valueOf(amount)));
    }

    private DepositHold hold() {
        return holds.findAll().stream().filter(hold -> tripId.equals(hold.getTripId())).findFirst().orElseThrow();
    }

    private List<MaintenanceTicket> ticketsForScooter() {
        return tickets.findAll().stream().filter(ticket -> ticket.getScooterId().equals(scooterId)).toList();
    }
}
