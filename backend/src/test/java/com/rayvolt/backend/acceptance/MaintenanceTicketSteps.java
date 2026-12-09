package com.rayvolt.backend.acceptance;

import com.rayvolt.backend.support.TestRiders;
import com.rayvolt.backend.model.MaintenanceTicketPriority;
import com.rayvolt.backend.model.MaintenanceTicketStatus;
import com.rayvolt.backend.model.CommandReply;
import com.rayvolt.backend.model.MaintenanceTicketType;
import com.rayvolt.backend.model.PositionStatus;
import com.rayvolt.backend.model.RiderCategory;
import com.rayvolt.backend.model.Scooter;
import com.rayvolt.backend.model.ScooterCommand;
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
import com.rayvolt.backend.service.CommandService;
import com.rayvolt.backend.service.TelemetryService;
import com.rayvolt.backend.service.TripService;
import io.cucumber.java.Before;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import static com.rayvolt.backend.support.TestTokens.operator;
import static com.rayvolt.backend.support.TestTokens.technician;
import static com.rayvolt.backend.acceptance.LifecycleSpringConfiguration.NOW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.verify;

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
    @Autowired private CommandService commands;
    @Autowired private Clock clock;

    private Long scooterId;
    private Long otherScooterId;
    private Long tripId;
    private Long hubId;
    private Long firstTechnicianId;
    private Long secondTechnicianId;
    private JsonNode createdTicket;
    private JsonNode assignedTickets;
    private List<Integer> closeStatuses;

    @Before("@PT-38")
    public void cleanDatabase() {
        ((AdjustableClock) clock).set(NOW);
        clearInvocations(commands);
        jdbc.sql("DELETE FROM trip_bookings").update();
        jdbc.sql("DELETE FROM trips").update();
        jdbc.sql("DELETE FROM maintenance_tickets").update();
        jdbc.sql("DELETE FROM users WHERE email LIKE 'synthetic.maintenance.%@test.valdren.example'").update();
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
        otherScooterId = null;
        firstTechnicianId = null;
        secondTechnicianId = null;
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

    @When("telemetry reports a fault for the scooter")
    public void telemetryReportsFault() {
        telemetry.record(new TelemetryReading(scooterId, NOW, 80, true,
                0, hubId, 40.612, -8.7175, PositionStatus.AT_HUB, true));
    }

    @Given("the clear-fault command will succeed")
    public void clearFaultCommandWillSucceed() {
        doReturn(CompletableFuture.completedFuture(new CommandReply(scooterId, NOW, "acceptance-command",
                ScooterCommand.CLEAR_FAULT, CommandReply.Status.COMPLETED, null)))
                .when(commands).send(scooterId, ScooterCommand.CLEAR_FAULT);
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

    @Given("staff accounts exist for ticket assignment")
    public void staffAccountsExistForAssignment() {
        firstTechnicianId = insertTechnician("Synthetic Technician A",
                "synthetic.maintenance.a@test.valdren.example");
        secondTechnicianId = insertTechnician("Synthetic Technician B",
                "synthetic.maintenance.b@test.valdren.example");
    }

    @Given("another scooter is available")
    public void anotherScooterIsAvailable() {
        otherScooterId = fleet.add("Cargo", hubId).getId();
    }

    @When("the operator assigns the latest ticket to the first technician")
    public void assignLatestTicketToFirstTechnician() throws Exception {
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch(
                        "/api/maintenance-tickets/" + createdTicket.path("id").asLong() + "/assignee")
                        .with(operator())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AssignTicketRequest(firstTechnicianId))))
                .andExpect(status().isOk());
    }

    @When("the first technician starts the latest ticket")
    public void firstTechnicianStartsLatestTicket() throws Exception {
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .patch("/api/maintenance-tickets/" + createdTicket.path("id").asLong() + "/start")
                        .with(technician(firstTechnicianId.toString())))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .jsonPath("$.status").value("IN_PROGRESS"));
    }

    @When("time advances past the ticket deadline")
    public void timeAdvancesPastTheTicketDeadline() {
        ((AdjustableClock) clock).set(NOW.plusSeconds(5 * 60 * 60));
    }

    @When("the first technician closes the ticket with note {string}")
    public void firstTechnicianClosesTicket(String note) throws Exception {
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post("/api/maintenance-tickets/" + createdTicket.path("id").asLong() + "/close")
                        .with(technician(firstTechnicianId.toString()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CloseTicketRequest(note))))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .jsonPath("$.closedLate").value(true))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .jsonPath("$.closeNote").value(note));
    }

    @When("two requests close the ticket concurrently")
    public void twoRequestsCloseTicketConcurrently() throws Exception {
        Long ticketId = createdTicket.path("id").asLong();
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<Integer> first = executor.submit(() -> closeAtSameTime(start, ticketId, "Synthetic close A"));
            Future<Integer> second = executor.submit(() -> closeAtSameTime(start, ticketId, "Synthetic close B"));
            start.countDown();
            closeStatuses = List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS));
        }
    }

    private int closeAtSameTime(CountDownLatch start, Long ticketId, String note) throws Exception {
        if (!start.await(5, TimeUnit.SECONDS)) {
            throw new IllegalStateException("Concurrent close did not start");
        }
        return mvc.perform(post("/api/maintenance-tickets/" + ticketId + "/close")
                        .with(technician(firstTechnicianId.toString()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CloseTicketRequest(note))))
                .andReturn().getResponse().getStatus();
    }

    @Then("exactly one close succeeds and the other is rejected without replacing the note")
    public void exactlyOneCloseSucceeds() {
        assertThat(closeStatuses).containsExactlyInAnyOrder(200, 409);
        Long ticketId = createdTicket.path("id").asLong();
        String note = jdbc.sql("SELECT close_note FROM maintenance_tickets WHERE id = :ticketId")
                .param("ticketId", ticketId).query(String.class).single();
        assertThat(note).isIn("Synthetic close A", "Synthetic close B");
        assertThat(jdbc.sql("SELECT closed_at FROM maintenance_tickets WHERE id = :ticketId")
                .param("ticketId", ticketId).query(Instant.class).single()).isEqualTo(NOW);
    }

    @Then("the ticket is CLOSED late and the scooter is AVAILABLE")
    public void ticketIsClosedLateAndScooterAvailable() {
        Long ticketId = createdTicket.path("id").asLong();
        assertThat(jdbc.sql("SELECT status FROM maintenance_tickets WHERE id = :ticketId")
                .param("ticketId", ticketId).query(String.class).single()).isEqualTo("CLOSED");
        assertThat(jdbc.sql("SELECT close_note FROM maintenance_tickets WHERE id = :ticketId")
                .param("ticketId", ticketId).query(String.class).single()).isEqualTo("Brake fault repaired");
        assertThat(jdbc.sql("SELECT closed_at FROM maintenance_tickets WHERE id = :ticketId")
                .param("ticketId", ticketId).query(Instant.class).single())
                .isEqualTo(NOW.plusSeconds(5 * 60 * 60));
        assertThat(jdbc.sql("SELECT closed_late FROM maintenance_tickets WHERE id = :ticketId")
                .param("ticketId", ticketId).query(Boolean.class).single()).isTrue();
        assertThat(fleet.get(scooterId).getStatus()).isEqualTo(ScooterStatus.AVAILABLE);
    }

    @Then("the clear-fault command was sent")
    public void clearFaultCommandWasSent() {
        verify(commands).send(scooterId, ScooterCommand.CLEAR_FAULT);
    }

    @When("the operator creates an earlier ticket on the other scooter")
    public void createEarlierTicketOnOtherScooter() throws Exception {
        String request = objectMapper.writeValueAsString(new TicketRequest(otherScooterId,
                MaintenanceTicketType.REPAIR, "Synthetic urgent issue", MaintenanceTicketPriority.HIGH));
        String response = mvc.perform(post("/api/maintenance-tickets")
                        .with(operator())
                        .contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        createdTicket = objectMapper.readTree(response);
    }

    @Then("the first technician sees only their tickets ordered by SLA deadline")
    public void verifyAssignedTicketsAreSortedAndIncludeScooterDetails() throws Exception {
        var result = mvc.perform(
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                                .get("/api/maintenance-tickets/assigned")
                                .with(technician(firstTechnicianId.toString())))
                .andExpect(status().isOk())
                .andReturn();
        assignedTickets = objectMapper.readTree(result.getResponse().getContentAsString());
        assertThat(assignedTickets.size()).isEqualTo(2);
        assertThat(assignedTickets.get(0).path("priority").asText()).isEqualTo("HIGH");
        assertThat(assignedTickets.get(0).path("scooterType").asText()).isEqualTo("Cargo");
        assertThat(assignedTickets.get(0).path("hubName").asText()).isEqualTo("Main Gate");
        assertThat(assignedTickets.get(0).path("type").asText()).isEqualTo("REPAIR");
        assertThat(Instant.parse(assignedTickets.get(0).path("slaDeadline").asText()))
                .isBefore(Instant.parse(assignedTickets.get(1).path("slaDeadline").asText()));
    }

    @Then("the second technician sees no assigned tickets")
    public void secondTechnicianHasNoAssignedTickets() throws Exception {
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get("/api/maintenance-tickets/assigned")
                        .with(technician(secondTechnicianId.toString())))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                        .json("[]"));
    }

    @When("the first technician starts their earliest ticket")
    public void firstTechnicianStartsEarliestTicket() throws Exception {
        Long ticketId = assignedTickets.get(0).path("id").asLong();
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .patch("/api/maintenance-tickets/" + ticketId + "/start")
                        .with(technician(firstTechnicianId.toString())))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .jsonPath("$.status").value("IN_PROGRESS"));
    }

    @Then("the earliest ticket is IN_PROGRESS")
    public void earliestTicketIsInProgress() {
        Long ticketId = assignedTickets.get(0).path("id").asLong();
        String status = jdbc.sql("SELECT status FROM maintenance_tickets WHERE id = :ticketId")
                .param("ticketId", ticketId).query(String.class).single();
        assertThat(status).isEqualTo(MaintenanceTicketStatus.IN_PROGRESS.name());
    }

    @Then("the second technician cannot start the earliest ticket")
    public void secondTechnicianCannotStartEarliestTicket() throws Exception {
        Long ticketId = assignedTickets.get(0).path("id").asLong();
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .patch("/api/maintenance-tickets/" + ticketId + "/start")
                        .with(technician(secondTechnicianId.toString())))
                .andExpect(status().isForbidden());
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

    private record AssignTicketRequest(Long technicianId) {
    }

    private record CloseTicketRequest(String note) {
    }

    private Long insertTechnician(String name, String email) {
        return jdbc.sql("""
                INSERT INTO users (name, email, password_hash, role)
                VALUES (:name, :email, 'unused-test-hash', 'TECHNICIAN')
                RETURNING id
                """)
                .param("name", name)
                .param("email", email)
                .query(Long.class).single();
    }
}
