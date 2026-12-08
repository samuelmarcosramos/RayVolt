package com.rayvolt.backend.acceptance;

import com.rayvolt.backend.support.TestRiders;
import com.rayvolt.backend.model.MaintenanceTicketPriority;
import com.rayvolt.backend.model.MaintenanceTicketType;
import com.rayvolt.backend.model.PositionStatus;
import com.rayvolt.backend.model.RiderCategory;
import com.rayvolt.backend.model.Scooter;
import com.rayvolt.backend.model.ScooterStatus;
import com.rayvolt.backend.model.StateChangeCause;
import com.rayvolt.backend.model.TelemetryReading;
import com.rayvolt.backend.model.Trip;
import com.rayvolt.backend.model.TripBooking;
import com.rayvolt.backend.model.TripRider;
import com.rayvolt.backend.repository.TripBookingRepository;
import com.rayvolt.backend.repository.TripRiderRepository;
import com.rayvolt.backend.repository.TripRepository;
import com.rayvolt.backend.service.FleetService;
import com.rayvolt.backend.service.TelemetryService;
import com.rayvolt.backend.service.TripService;
import io.cucumber.java.Before;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import static com.rayvolt.backend.support.TestTokens.operator;
import static com.rayvolt.backend.acceptance.LifecycleSpringConfiguration.NOW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import java.math.BigDecimal;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

public class MaintenanceTicketSteps {
    @Autowired private FleetService fleet;
    @Autowired private JdbcClient jdbc;
    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private TripBookingRepository bookings;
    @Autowired private TripRiderRepository riders;
    @Autowired private TripRepository trips;
    @Autowired private TripService tripService;
    @Autowired private TelemetryService telemetry;

    private Long scooterId;
    private Long tripId;
    private Long hubId;
    private JsonNode createdTicket;

    @Before("@PT-38")
    public void cleanDatabase() {
        jdbc.sql("DELETE FROM trip_bookings").update();
        jdbc.sql("DELETE FROM trips").update();
        jdbc.sql("DELETE FROM maintenance_tickets").update();
        jdbc.sql("DELETE FROM scooter_state_history").update();
        jdbc.sql("DELETE FROM scooter_state").update();
        jdbc.sql("DELETE FROM scooters").update();
    }

    @Given("a scooter is in {word} state")
    public void scooterInState(String state) {
        hubId = jdbc.sql("SELECT id FROM hubs WHERE name = 'Main Gate'").query(Long.class).single();
        Scooter scooter = fleet.add("Standard", hubId);
        scooterId = scooter.getId();
        tripId = null;
        ScooterStatus status = ScooterStatus.valueOf(state);
        if (status != ScooterStatus.AVAILABLE) {
            fleet.changeStatus(scooterId, status, StateChangeCause.USER);
        }
        if (status == ScooterStatus.RESERVED) {
            long riderId = scooterId + 10_000_000L;
            TestRiders.save(jdbc, riders, new TripRider(riderId, RiderCategory.WORKER, true, null));
            bookings.save(new TripBooking(scooterId, riderId, NOW.plusSeconds(600)));
        }
        if (status == ScooterStatus.IN_USE) {
            tripId = trips.save(new Trip(scooterId, NOW.minusSeconds(600), hubId, 0,
                    30, new BigDecimal("0.50"))).getId();
            telemetry.record(new TelemetryReading(scooterId, NOW, 80, true,
                    0, hubId, 40.612, -8.7175, PositionStatus.AT_HUB, false));
        }
    }

    @When("a telemetry fault moves the reserved scooter to maintenance")
    public void faultMovesReservedScooterToMaintenance() {
        telemetry.record(new TelemetryReading(scooterId, NOW, 80, true,
                0, hubId, 40.612, -8.7175, PositionStatus.AT_HUB, true));
    }

    @When("the operator creates a {word} ticket with {word} priority")
    public void createTicket(String type, String priority) throws Exception {
        String request = objectMapper.writeValueAsString(new TicketRequest(
                scooterId, MaintenanceTicketType.valueOf(type), "Synthetic maintenance issue",
                MaintenanceTicketPriority.valueOf(priority)));
        String response = mvc.perform(post("/api/maintenance-tickets").with(operator())
                        .contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        createdTicket = objectMapper.readTree(response);
    }

    @Then("the ticket is open with SLA deadline {string} and the scooter is in {word} state")
    public void verifyTicketAndScooter(String deadline, String status) {
        assertThat(createdTicket.path("id").asLong()).isPositive();
        assertThat(createdTicket.path("status").asText()).isEqualTo("OPEN");
        assertThat(Instant.parse(createdTicket.path("createdAt").asText())).isEqualTo(NOW);
        assertThat(Instant.parse(createdTicket.path("slaDeadline").asText())).isEqualTo(Instant.parse(deadline));
        assertThat(fleet.get(scooterId).getStatus()).isEqualTo(ScooterStatus.valueOf(status));
        assertThat(bookings.existsById(scooterId)).as("Maintenance removes the scooter booking").isFalse();
    }

    @When("the in-use scooter completes its ride")
    public void completeRide() {
        tripService.end(tripId);
    }

    @When("the technician moves the ticket to in progress before the ride ends")
    public void moveTicketToInProgress() {
        int updated = jdbc.sql("""
                UPDATE maintenance_tickets SET status = 'IN_PROGRESS' WHERE scooter_id = :scooterId
                """).param("scooterId", scooterId).update();
        assertThat(updated).as("The created maintenance ticket is marked in progress").isEqualTo(1);
    }

    @Then("the ticket is in progress and the scooter is in maintenance")
    public void verifyInProgressTicketAfterRideEnd() {
        String status = jdbc.sql("""
                SELECT status FROM maintenance_tickets WHERE scooter_id = :scooterId
                """).param("scooterId", scooterId).query(String.class).single();
        assertThat(status).isEqualTo("IN_PROGRESS");
        assertThat(fleet.get(scooterId).getStatus()).isEqualTo(ScooterStatus.MAINTENANCE);
        assertThat(trips.findById(tripId).orElseThrow().getEndedAt()).isEqualTo(NOW);
    }

    private record TicketRequest(Long scooterId, MaintenanceTicketType type, String description,
            MaintenanceTicketPriority priority) {
    }
}
