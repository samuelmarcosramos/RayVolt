package com.rayvolt.backend.acceptance;

import com.jayway.jsonpath.JsonPath;
import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.*;
import com.rayvolt.backend.service.*;
import com.rayvolt.backend.support.TestRiders;
import io.cucumber.java.After;
import io.cucumber.java.Before;
import io.cucumber.java.en.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import static com.rayvolt.backend.acceptance.LifecycleSpringConfiguration.NOW;
import static com.rayvolt.backend.support.TestTokens.rider;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/** Steps for the rules a client manager sets per rider role: max trip time (PT-49) and allowed hours (PT-50). */
public class RoleRulesSteps {
    private static final String MANAGER = "manager@rules.valdren.example";
    private static final String PASSWORD = "Rules-pass-1";
    private static final List<Long> WORKERS = List.of(8401L, 8402L);

    @Autowired MockMvc mvc;
    @Autowired Clock clock;
    @Autowired JdbcClient jdbc;
    @Autowired CommandService commands;
    @Autowired UserAccountRepository users;
    @Autowired PasswordEncoder passwords;
    @Autowired TripPolicyRepository policies;
    @Autowired TripRiderRepository riders;
    @Autowired TripRulesService rules;
    @Autowired ScooterRepository scooters;
    @Autowired ScooterStateRepository states;
    @Autowired TripRepository trips;
    @Autowired TripService tripService;
    @Autowired TelemetryService telemetry;
    private final Map<Long, Long> tripOfWorker = new HashMap<>();
    private final List<Long> scooterIds = new ArrayList<>();
    private String managerToken;
    private Long hubId;
    private MvcResult result;

    @Before("@PT-49 or @PT-50")
    @After("@PT-49 or @PT-50")
    public void clean() {
        ((AdjustableClock) clock).set(NOW);
        RideTestData.clear(jdbc, commands);
        for (String table : List.of("scooter_state_history", "scooter_state")) {
            jdbc.sql("DELETE FROM " + table + " WHERE scooter_id IN (:ids)").param("ids", ids()).update();
        }
        jdbc.sql("DELETE FROM scooters WHERE id IN (:ids)").param("ids", ids()).update();
        jdbc.sql("DELETE FROM users WHERE email = :email").param("email", MANAGER).update();
        scooterIds.clear();
        tripOfWorker.clear();
    }

    /** The IN list must not be empty. */
    private List<Long> ids() {
        return scooterIds.isEmpty() ? List.of(-1L) : scooterIds;
    }

    @Given("every rider role has a max trip time of {int} minutes and the grace period is {int} minutes")
    public void policies(int maxMinutes, int graceMinutes) {
        for (RiderCategory category : RiderCategory.values()) {
            policies.save(new TripPolicy(category, LocalTime.MIN, LocalTime.MIN, "Europe/Lisbon", 10, maxMinutes,
                    new BigDecimal("0.50"), Set.of("Standard")));
        }
        rules.update(new RuleValues(10, graceMinutes, new BigDecimal("0.50"), new BigDecimal("5.00"),
                BigDecimal.ZERO, new BigDecimal("2.00"), new BigDecimal("20.00")), "synthetic-manager");
        hubId = jdbc.sql("SELECT id FROM hubs WHERE name = 'Main Gate'").query(Long.class).single();
        for (Long worker : WORKERS) {
            TestRiders.save(jdbc, riders, new TripRider(worker, RiderCategory.WORKER, true, null));
        }
    }

    @Given("a client manager is logged in to set the rules")
    public void managerLoggedIn() throws Exception {
        users.save(new UserAccount("Rules Manager", MANAGER, passwords.encode(PASSWORD), Role.CLIENT_MANAGER, null));
        MvcResult login = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + MANAGER + "\",\"password\":\"" + PASSWORD + "\"}")).andReturn();
        managerToken = JsonPath.read(login.getResponse().getContentAsString(), "$.token");
    }

    @When("the client manager sets the max trip time of {word} to {int}")
    public void setMax(String category, int minutes) throws Exception {
        result = mvc.perform(put("/api/rules/categories/" + category + "/max-minutes")
                .header("Authorization", "Bearer " + managerToken).contentType(MediaType.APPLICATION_JSON)
                .content("{\"maxMinutes\":" + minutes + "}")).andReturn();
    }

    @Given("the client manager set the max trip time of {word} to {int}")
    public void maxWasSet(String category, int minutes) throws Exception {
        setMax(category, minutes);
        maxRequestReturns(200);
    }

    @Then("the max trip time request returns {int}")
    public void maxRequestReturns(int status) {
        assertThat(result.getResponse().getStatus()).as("Max trip time request").isEqualTo(status);
    }

    @Then("the max trip time outcome is {}")
    public void maxOutcome(String outcome) throws Exception {
        if ("saved".equals(outcome)) {
            maxRequestReturns(200);
        } else {
            maxRequestReturns(400);
            assertThat(JsonPath.<String>read(result.getResponse().getContentAsString(), "$.detail")).isEqualTo(outcome);
        }
    }

    @Then("the max trip time of {word} is {int} minutes")
    public void storedMax(String category, int minutes) throws Exception {
        MvcResult list = mvc.perform(get("/api/rules/categories").header("Authorization", "Bearer " + managerToken))
                .andReturn();
        List<Integer> stored = JsonPath.read(list.getResponse().getContentAsString(),
                "$[?(@.category == '" + category + "')].maxMinutes");
        assertThat(stored).as("Max trip time of " + category).containsExactly(minutes);
    }

    private Long worker(String which) {
        return "first".equals(which) ? WORKERS.get(0) : WORKERS.get(1);
    }

    private Long newScooter() {
        Long scooterId = scooters.save(new Scooter("Standard", hubId)).getId();
        scooterIds.add(scooterId);
        states.save(new ScooterState(new TelemetryReading(scooterId, clock.instant(), 80, true, 0, hubId,
                40, -8, PositionStatus.AT_HUB, false), clock.instant()));
        return scooterId;
    }

    private MvcResult asWorker(String which, String path) throws Exception {
        return mvc.perform(post(path).with(rider(worker(which).toString()))
                .contentType(MediaType.APPLICATION_JSON).content("{\"scooterId\":" + newScooter() + "}")).andReturn();
    }

    @Given("the {word} worker started a trip")
    @When("the {word} worker starts a trip")
    public void startTrip(String which) throws Exception {
        MvcResult start = asWorker(which, "/api/trips");
        assertThat(start.getResponse().getStatus()).as("Trip start of the " + which + " worker").isEqualTo(201);
        tripOfWorker.put(worker(which), ((Number) JsonPath.read(start.getResponse().getContentAsString(), "$.id"))
                .longValue());
    }

    @Then("the {word} worker's trip keeps a max time of {int} minutes")
    @Then("the {word} worker's trip has a max time of {int} minutes")
    public void tripMax(String which, int minutes) {
        Integer stored = jdbc.sql("SELECT max_minutes FROM trips WHERE id = :id")
                .param("id", tripOfWorker.get(worker(which))).query(Integer.class).single();
        assertThat(stored).as("Max time of the " + which + " worker's trip").isEqualTo(minutes);
    }

    @When("the first worker ends the trip at a hub after {int} seconds")
    public void endTrip(int seconds) {
        Trip trip = trips.findById(tripOfWorker.get(WORKERS.get(0))).orElseThrow();
        Instant end = trip.getStartedAt().plusSeconds(seconds);
        ((AdjustableClock) clock).set(end);
        telemetry.record(new TelemetryReading(trip.getScooterId(), end, 80, false, 0, hubId, 40, -8,
                PositionStatus.AT_HUB, false));
        tripService.end(trip.getId());
    }

    @Given("every rider role may use scooters all day")
    public void allDay() {
        policies(30, 5);
    }

    @When("the client manager sets the hours of {word} from {string} until {string}")
    public void setHours(String category, String from, String until) throws Exception {
        sendHours(category, "{\"allowedFrom\":\"" + from + "\",\"allowedUntil\":\"" + until + "\"}");
    }

    @When("the client manager sets the hours of {word} without an end hour")
    public void setHoursWithoutEnd(String category) throws Exception {
        sendHours(category, "{\"allowedFrom\":\"08:00\"}");
    }

    private void sendHours(String category, String body) throws Exception {
        result = mvc.perform(put("/api/rules/categories/" + category + "/hours")
                .header("Authorization", "Bearer " + managerToken).contentType(MediaType.APPLICATION_JSON)
                .content(body)).andReturn();
    }

    @Given("the client manager set the hours of {word} from {string} until {string}")
    public void hoursWereSet(String category, String from, String until) throws Exception {
        setHours(category, from, until);
        maxRequestReturns(200);
    }

    @Then("the hours request outcome is {}")
    public void hoursOutcome(String outcome) throws Exception {
        maxOutcome(outcome);
    }

    @Then("{word} may use scooters from {string} until {string}")
    public void storedHours(String category, String from, String until) throws Exception {
        MvcResult list = mvc.perform(get("/api/rules/categories").header("Authorization", "Bearer " + managerToken))
                .andReturn();
        String body = list.getResponse().getContentAsString();
        String filter = "$[?(@.category == '" + category + "')].";
        assertThat(JsonPath.<List<String>>read(body, filter + "allowedFrom")).as("Start hour of " + category)
                .singleElement().asString().startsWith(from);
        assertThat(JsonPath.<List<String>>read(body, filter + "allowedUntil")).as("End hour of " + category)
                .singleElement().asString().startsWith(until);
    }

    @When("the Valdren clock shows {string}")
    public void clockShows(String instant) {
        ((AdjustableClock) clock).set(Instant.parse(instant));
    }

    @When("the first worker tries to {word} a scooter")
    public void tryUse(String action) throws Exception {
        result = asWorker("first", "book".equals(action) ? "/api/bookings" : "/api/trips");
    }

    @Then("the worker request outcome is {}")
    public void useOutcome(String outcome) throws Exception {
        if ("allowed".equals(outcome)) {
            assertThat(result.getResponse().getStatus()).as("Use inside the allowed hours").isEqualTo(201);
        } else {
            assertThat(result.getResponse().getStatus()).as("Use outside the allowed hours").isEqualTo(403);
            assertThat(JsonPath.<String>read(result.getResponse().getContentAsString(), "$.detail")).isEqualTo(outcome);
        }
    }

    @Then("the first worker's trip is still running")
    public void stillRunning() {
        Trip trip = trips.findById(tripOfWorker.get(WORKERS.get(0))).orElseThrow();
        assertThat(trip.getEndedAt()).as("Trip end").isNull();
        assertThat(scooters.findById(trip.getScooterId()).orElseThrow().getStatus())
                .as("Scooter of the running trip").isEqualTo(ScooterStatus.IN_USE);
    }

    @Then("the first worker can end the trip at a hub")
    public void endsNow() {
        Trip trip = trips.findById(tripOfWorker.get(WORKERS.get(0))).orElseThrow();
        telemetry.record(new TelemetryReading(trip.getScooterId(), clock.instant(), 80, false, 0, hubId, 40, -8,
                PositionStatus.AT_HUB, false));
        assertThat(tripService.end(trip.getId()).getEndedAt()).as("Trip ended after the hours").isEqualTo(clock.instant());
    }

    @Then("the trip is charged {int} overtime minutes")
    public void overtime(int minutes) {
        Trip trip = trips.findById(tripOfWorker.get(WORKERS.get(0))).orElseThrow();
        assertThat(trip.getOvertimeMinutes()).as("Overtime minutes after max time plus grace").isEqualTo(minutes);
        assertThat(trip.getOvertimeCharge()).isEqualByComparingTo(new BigDecimal("0.50").multiply(BigDecimal.valueOf(minutes)));
    }
}
