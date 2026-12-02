package com.rayvolt.backend.acceptance;

import com.rayvolt.backend.model.MaintenanceTicketPriority;
import com.rayvolt.backend.model.MaintenanceTicketType;
import com.rayvolt.backend.model.RiderCategory;
import com.rayvolt.backend.model.Scooter;
import com.rayvolt.backend.model.ScooterStatus;
import com.rayvolt.backend.model.StateChangeCause;
import com.rayvolt.backend.model.TripBooking;
import com.rayvolt.backend.model.TripRider;
import com.rayvolt.backend.service.FleetService;
import com.rayvolt.backend.repository.TripBookingRepository;
import com.rayvolt.backend.repository.TripRiderRepository;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import io.cucumber.java.Before;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import static com.rayvolt.backend.acceptance.LifecycleSpringConfiguration.NOW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

public class MaintenanceTicketSteps {
    @Autowired private FleetService fleet;
    @Autowired private JdbcClient jdbc;
    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private TripBookingRepository bookings;
    @Autowired private TripRiderRepository riders;

    private Long scooterId;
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
        Long hubId = jdbc.sql("SELECT id FROM hubs WHERE name = 'Main Gate'").query(Long.class).single();
        Scooter scooter = fleet.add("Standard", hubId);
        scooterId = scooter.getId();
        ScooterStatus status = ScooterStatus.valueOf(state);
        if (status != ScooterStatus.AVAILABLE) {
            fleet.changeStatus(scooterId, status, StateChangeCause.USER);
        }
        if (status == ScooterStatus.RESERVED) {
            long riderId = scooterId + 10_000_000L;
            riders.save(new TripRider(riderId, RiderCategory.WORKER, true, null));
            bookings.save(new TripBooking(scooterId, riderId, NOW.plusSeconds(600)));
        }
    }

    @When("the operator creates a {word} ticket with {word} priority")
    public void createTicket(String type, String priority) throws Exception {
        String request = objectMapper.writeValueAsString(new TicketRequest(
                scooterId, MaintenanceTicketType.valueOf(type), "Synthetic maintenance issue",
                MaintenanceTicketPriority.valueOf(priority)));
        String response = mvc.perform(post("/api/maintenance-tickets")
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
        fleet.changeStatus(scooterId, ScooterStatus.AVAILABLE, StateChangeCause.USER);
    }

    private record TicketRequest(Long scooterId, MaintenanceTicketType type, String description,
            MaintenanceTicketPriority priority) {
    }
}
