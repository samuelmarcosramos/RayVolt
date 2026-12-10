package com.rayvolt.backend.acceptance;

import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.*;
import com.rayvolt.backend.service.*;
import com.rayvolt.backend.support.TestRiders;
import io.cucumber.java.Before;
import io.cucumber.java.After;
import io.cucumber.java.en.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import static com.rayvolt.backend.acceptance.LifecycleSpringConfiguration.NOW;
import static com.rayvolt.backend.support.TestTokens.rider;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

public class DepositSteps {
    private static final Long RIDER = 8155L;
    @Autowired JdbcClient jdbc;
    @Autowired MockMvc mvc;
    @Autowired Clock clock;
    @Autowired TripRulesService rules;
    @Autowired TripRiderRepository riders;
    @Autowired TripPolicyRepository policies;
    @Autowired TripRepository trips;
    @Autowired ScooterRepository scooters;
    @Autowired ScooterStateRepository states;
    @Autowired DepositAccountRepository accounts;
    @Autowired CommandService commands;
    private Long scooterId;
    private Long hubId;
    private Long tripId;
    private ResultActions response;
    private List<Integer> concurrentStatuses;
    private volatile CompletableFuture<CommandReply> lockReply;

    @Before(value = "@PT-55", order = 1)
    public void observeLockConfirmation() {
        lockReply = null;
        doAnswer(call -> {
            @SuppressWarnings("unchecked")
            CompletableFuture<CommandReply> reply = (CompletableFuture<CommandReply>) call.callRealMethod();
            lockReply = reply;
            return reply;
        }).when(commands).send(anyLong(), eq(ScooterCommand.LOCK));
    }

    @After("@PT-55")
    public void restoreCommands() {
        doCallRealMethod().when(commands).send(anyLong(), eq(ScooterCommand.LOCK));
    }

    @Before("@PT-55")
    @After("@PT-55")
    public void clearDepositJourney() {
        ((AdjustableClock) clock).set(NOW);
        RideTestData.clear(jdbc, commands);
        jdbc.sql("DELETE FROM trip_rules WHERE changed_by = 'pt55-test'").update();
        for (String table : List.of("maintenance_tickets", "scooter_state_history", "scooter_state", "scooters")) {
            jdbc.sql("DELETE FROM " + table).update();
        }
    }

    @Given("a deposit journey for a {word} with sandbox balance {string}")
    public void fixture(String category, String balance) {
        var riderCategory = RiderCategory.valueOf(category);
        TestRiders.save(jdbc, riders, new TripRider(RIDER, riderCategory, true, LocalDate.of(2026, 12, 31)));
        policies.save(new TripPolicy(riderCategory, LocalTime.MIN, LocalTime.MIN, "Europe/Lisbon",
                30, Set.of("Standard")));
        rules.update(new RuleValues(10, 5, new BigDecimal("0.50"), new BigDecimal("5.00"),
                new BigDecimal("7.50"), new BigDecimal("2.00"), new BigDecimal("20.00")), "pt55-test");
        accounts.save(new DepositAccount(RIDER, new BigDecimal(balance)));
        hubId = jdbc.sql("SELECT id FROM hubs WHERE name = 'Main Gate'").query(Long.class).single();
        scooterId = scooters.save(new Scooter("Standard", hubId)).getId();
        states.save(new ScooterState(new TelemetryReading(scooterId, NOW, 80, true, 0, hubId,
                40, -8, PositionStatus.AT_HUB, false), NOW));
    }

    @Given("the deposit journey no-hub fee is {string} EUR")
    public void noHubFee(String fee) { changeRules("20.00", fee); }

    @When("the current deposit and no-hub fee change to {string} and {string} EUR")
    public void changeRules(String deposit, String fee) {
        var current = rules.current().getValues();
        rules.update(new RuleValues(10, 5, current.overtimeRate(), new BigDecimal(fee), current.damageFee(),
                current.speedingFee(), new BigDecimal(deposit)), "pt55-test");
    }

    @When("the deposit journey starts")
    public void start() throws Exception {
        response = mvc.perform(post("/api/trips").with(rider(RIDER.toString())).contentType("application/json")
                .content("{\"scooterId\":" + scooterId + "}"));
        tripId = trips.findAll().stream().findFirst().map(Trip::getId).orElse(null);
        if (tripId != null) clearInvocations(commands);
    }

    @Then("the deposit start returns {int} and holds {string} EUR")
    public void held(int status, String amount) throws Exception {
        response.andExpect(status().is(status));
        BigDecimal expected = new BigDecimal(amount);
        BigDecimal held = jdbc.sql("SELECT COALESCE(SUM(amount),0) FROM deposit_holds").query(BigDecimal.class).single();
        assertThat(held).as("Only deposit-paying categories have a hold").isEqualByComparingTo(expected);
        assertThat(accounts.findById(RIDER).orElseThrow().getAvailableBalance()).isEqualByComparingTo(new BigDecimal("40").subtract(expected));
    }

    @Then("the deposit start returns 409 without a trip, hold or unlock")
    public void failedStart() throws Exception {
        response.andExpect(status().isConflict()).andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("Deposit hold failed")));
        assertThat(trips.count()).isZero();
        assertThat(jdbc.sql("SELECT COUNT(*) FROM deposit_holds").query(Integer.class).single()).isZero();
        assertThat(accounts.findById(RIDER).orElseThrow().getAvailableBalance()).isEqualByComparingTo("19.99");
        assertThat(scooters.findById(scooterId).orElseThrow().getStatus()).isEqualTo(ScooterStatus.AVAILABLE);
        verify(commands, never()).send(scooterId, ScooterCommand.UNLOCK);
    }

    private void endTelemetry(int seconds, String location, boolean damage) {
        ((AdjustableClock) clock).set(NOW.plusSeconds(seconds));
        boolean atHub = location.equals("at-hub");
        states.save(new ScooterState(new TelemetryReading(scooterId, clock.instant(), 80, true, 0,
                atHub ? hubId : null, 40, -8, atHub ? PositionStatus.AT_HUB : PositionStatus.OUTSIDE_HUB, damage), clock.instant()));
    }

    @When("the deposit journey ends after {int} seconds {word} with damage {word}")
    public void end(int seconds, String location, String damage) throws Exception {
        endTelemetry(seconds, location, Boolean.parseBoolean(damage));
        endAgain();
    }

    @When("the deposit journey ends again")
    public void endAgain() throws Exception {
        response = mvc.perform(post("/api/trips/" + tripId + "/end").with(rider(RIDER.toString())));
    }

    @Then("the deposit end returns {int} with {string} EUR captured and {string} EUR released")
    public void settled(int status, String captured, String released) throws Exception {
        response.andExpect(status().is(status));
        Trip saved = trips.findById(tripId).orElseThrow();
        assertThat(saved.getDepositSettlement().heldAmount()).isEqualByComparingTo("20");
        assertThat(saved.getDepositSettlement().capturedAmount()).isEqualByComparingTo(captured);
        assertThat(saved.getDepositSettlement().releasedAmount()).isEqualByComparingTo(released);
        assertThat(jdbc.sql("SELECT captured_amount FROM deposit_holds WHERE trip_id = :id").param("id", tripId)
                .query(BigDecimal.class).single()).isEqualByComparingTo(captured);
        assertThat(jdbc.sql("SELECT status FROM deposit_holds WHERE trip_id = :id").param("id", tripId)
                .query(String.class).single()).isEqualTo(new BigDecimal(captured).signum() == 0 ? "RELEASED" : "CAPTURED");
        assertLockConfirmed();
    }

    @Then("the sandbox available balance is {string} EUR")
    public void balance(String expected) {
        assertThat(accounts.findById(RIDER).orElseThrow().getAvailableBalance()).isEqualByComparingTo(expected);
    }

    @Then("the recorded trip charges are {string} EUR")
    public void charges(String expected) {
        assertThat(trips.findById(tripId).orElseThrow().getTotalCharge()).isEqualByComparingTo(expected);
    }

    @Then("the repeated deposit end returns 409")
    public void repeatedEnd() throws Exception { response.andExpect(status().isConflict()); }

    @Then("the persisted deposit captured {string} EUR only once")
    public void capturedOnce(String expected) {
        assertThat(jdbc.sql("SELECT COUNT(*) FROM deposit_holds WHERE trip_id = :id").param("id", tripId).query(Integer.class).single()).isEqualTo(1);
        assertThat(jdbc.sql("SELECT captured_amount FROM deposit_holds WHERE trip_id = :id").param("id", tripId).query(BigDecimal.class).single()).isEqualByComparingTo(expected);
        verify(commands, atLeastOnce()).send(scooterId, ScooterCommand.LOCK);
        assertLockConfirmed();
    }

    private void assertLockConfirmed() {
        assertThat(lockReply).as("The adapter confirms the lock after a successful trip commit").isNotNull().isCompleted();
        assertThat(lockReply.join().status()).isEqualTo(CommandReply.Status.COMPLETED);
    }

    @When("two requests end the deposit journey concurrently outside a hub")
    public void concurrentEnd() throws Exception {
        endTelemetry(600, "outside", false);
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<Integer> end = () -> {
                if (!start.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Start timed out");
                return mvc.perform(post("/api/trips/" + tripId + "/end").with(rider(RIDER.toString())))
                        .andReturn().getResponse().getStatus();
            };
            var first = executor.submit(end);
            var second = executor.submit(end);
            start.countDown();
            concurrentStatuses = List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS));
        }
    }

    @Then("exactly one deposit end succeeds")
    public void oneEnd() { assertThat(concurrentStatuses).containsExactlyInAnyOrder(200, 409); }

    @When("the sandbox account becomes unavailable")
    public void missingAccount() { accounts.deleteById(RIDER); }

    @Then("the deposit end is rejected and the trip and hold remain active after locking")
    public void rolledBack() throws Exception {
        response.andExpect(status().isConflict());
        Trip saved = trips.findById(tripId).orElseThrow();
        assertThat(saved.getEndedAt()).isNull();
        assertThat(saved.getDepositSettlement()).isNull();
        assertThat(jdbc.sql("SELECT status FROM deposit_holds WHERE trip_id = :id").param("id", tripId).query(String.class).single()).isEqualTo("HELD");
        assertThat(scooters.findById(scooterId).orElseThrow().getStatus()).isEqualTo(ScooterStatus.IN_USE);
        assertLockConfirmed();
    }

    @Then("the journey ends with no deposit settlement")
    public void noDeposit() throws Exception {
        response.andExpect(status().isOk()).andExpect(jsonPath("$.depositSettlement").value(org.hamcrest.Matchers.nullValue()));
        assertThat(jdbc.sql("SELECT COUNT(*) FROM deposit_holds").query(Integer.class).single()).isZero();
        assertThat(trips.findById(tripId).orElseThrow().getTotalCharge()).isEqualByComparingTo("5");
    }

    @When("the rider ends the deposit journey reporting damage")
    public void reportDamage() throws Exception {
        endTelemetry(600, "at-hub", false);
        response = mvc.perform(post("/api/trips/" + tripId + "/end").with(rider(RIDER.toString()))
                .contentType("application/json").content("{\"reportDamage\":true,\"damageDescription\":\"Synthetic brake damage\"}"));
    }

    @Then("the damage report leaves the full deposit held")
    public void pendingTechnician() throws Exception {
        response.andExpect(status().isOk()).andExpect(jsonPath("$.depositSettlement").value(org.hamcrest.Matchers.nullValue()));
        assertThat(jdbc.sql("SELECT status FROM deposit_holds WHERE trip_id = :id").param("id", tripId)
                .query(String.class).single()).isEqualTo("HELD");
        assertThat(accounts.findById(RIDER).orElseThrow().getAvailableBalance()).isEqualByComparingTo("20");
    }
}
